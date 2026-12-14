package com.contentplanner.bluesky;

import com.contentplanner.bluesky.BlueskyClient.BlueskyException;
import com.contentplanner.common.BadRequestException;
import com.contentplanner.crypto.TokenCipher;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Connects a Bluesky account with an <b>app password</b> (Settings → App passwords on Bluesky). The
 * password is used once to create a session and is never stored; only the encrypted session tokens are.
 */
@Service
public class BlueskyService {

    private static final Logger log = LoggerFactory.getLogger(BlueskyService.class);
    /** Bluesky app passwords look like xxxx-xxxx-xxxx-xxxx. */
    static final Pattern APP_PASSWORD = Pattern.compile("[a-z0-9]{4}-[a-z0-9]{4}-[a-z0-9]{4}-[a-z0-9]{4}");

    private final BlueskyClient client;
    private final BlueskyAccountRepository accounts;
    private final TokenCipher cipher;

    public BlueskyService(BlueskyClient client, BlueskyAccountRepository accounts, TokenCipher cipher) {
        this.client = client;
        this.accounts = accounts;
        this.cipher = cipher;
    }

    public record Status(boolean connected, String handle, String did, Instant connectedAt) {
    }

    public record SessionInfo(String did, String pdsUrl, String accessJwt) {
    }

    @Transactional(readOnly = true)
    public Status status(Long userId) {
        return accounts.findById(userId)
                .map(a -> new Status(true, a.getHandle(), a.getDid(), a.getConnectedAt()))
                .orElse(new Status(false, null, null, null));
    }

    public boolean connected(Long userId) {
        return accounts.existsById(userId);
    }

    @Transactional
    public Status connect(Long userId, String handle, String appPassword) {
        String identifier = handle.trim().replaceFirst("^@", "");
        if (!APP_PASSWORD.matcher(appPassword.trim()).matches()) {
            throw new BadRequestException("Use an app password (format xxxx-xxxx-xxxx-xxxx), not your main password. "
                    + "Create one in Bluesky under Settings → Privacy and security → App passwords.");
        }
        BlueskyClient.Session session;
        try {
            session = client.createSession(identifier, appPassword.trim());
        } catch (BlueskyException e) {
            if (e.type == BlueskyException.Type.AUTH || e.type == BlueskyException.Type.INVALID) {
                throw new BadRequestException("Bluesky didn't accept that handle and app password");
            }
            throw BlueskyClient.asApiError(e);
        }
        BlueskyAccount account = accounts.findById(userId).orElseGet(BlueskyAccount::new);
        account.setUserId(userId);
        account.setHandle(session.handle());
        account.setDid(session.did());
        account.setPdsUrl(session.pdsUrl());
        account.setAccessJwtEnc(cipher.encrypt(session.accessJwt()));
        account.setRefreshJwtEnc(cipher.encrypt(session.refreshJwt()));
        account.setConnectedAt(Instant.now());
        accounts.save(account);
        log.info("User {} connected Bluesky account {}", userId, session.handle());
        return status(userId);
    }

    @Transactional
    public void disconnect(Long userId) {
        accounts.deleteById(userId);
    }

    @Transactional(readOnly = true)
    public Optional<SessionInfo> session(Long userId) {
        return accounts.findById(userId)
                .map(a -> new SessionInfo(a.getDid(), a.getPdsUrl(), cipher.decrypt(a.getAccessJwtEnc())));
    }

    /**
     * Exchanges the refresh token for a new session. If Bluesky has revoked it (app password deleted,
     * or it expired after months), the connection is removed and the user is asked to reconnect.
     */
    // The revoked connection is deleted and then the error rethrown: keep the delete.
    @Transactional(noRollbackFor = BlueskyException.class)
    public SessionInfo refresh(Long userId) {
        BlueskyAccount account = accounts.findById(userId)
                .orElseThrow(() -> new BlueskyException(BlueskyException.Type.AUTH, "Bluesky isn't connected"));
        try {
            BlueskyClient.Session fresh = client.refreshSession(account.getPdsUrl(), cipher.decrypt(account.getRefreshJwtEnc()));
            account.setAccessJwtEnc(cipher.encrypt(fresh.accessJwt()));
            account.setRefreshJwtEnc(cipher.encrypt(fresh.refreshJwt()));
            account.setHandle(fresh.handle().isBlank() ? account.getHandle() : fresh.handle());
            return new SessionInfo(account.getDid(), account.getPdsUrl(), fresh.accessJwt());
        } catch (BlueskyException e) {
            if (e.type == BlueskyException.Type.AUTH || e.type == BlueskyException.Type.EXPIRED_TOKEN
                    || e.type == BlueskyException.Type.INVALID) {
                accounts.delete(account);
                throw new BlueskyException(BlueskyException.Type.AUTH,
                        "Bluesky session ended; reconnect your account in Settings");
            }
            throw e;
        }
    }
}
