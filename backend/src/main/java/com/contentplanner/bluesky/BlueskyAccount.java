package com.contentplanner.bluesky;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bluesky_accounts")
@Getter
@Setter
@NoArgsConstructor
public class BlueskyAccount {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false)
    private String handle;

    @Column(nullable = false)
    private String did;

    @Column(name = "pds_url", nullable = false)
    private String pdsUrl;

    @Column(name = "access_jwt_enc", nullable = false)
    private String accessJwtEnc;

    @Column(name = "refresh_jwt_enc", nullable = false)
    private String refreshJwtEnc;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;
}
