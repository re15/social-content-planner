package com.contentplanner.media;

import com.contentplanner.common.ExternalServiceException;
import com.contentplanner.common.NotFoundException;
import com.contentplanner.config.AppProperties;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Supabase Storage (free tier: 1 GB) through its REST API. The bucket can stay private: the app
 * streams files to the browser through short-lived signed URLs of its own.
 */
@Service
@ConditionalOnProperty(prefix = "app.storage", name = "provider", havingValue = "supabase")
public class SupabaseStorageService implements StorageService {

    private final RestClient http;
    private final String bucket;

    public SupabaseStorageService(RestClient.Builder builder, AppProperties properties) {
        AppProperties.Storage config = properties.storage();
        if (config.supabaseUrl() == null || config.supabaseUrl().isBlank()
                || config.supabaseKey() == null || config.supabaseKey().isBlank()) {
            throw new IllegalStateException("STORAGE_PROVIDER=supabase needs SUPABASE_URL and SUPABASE_SERVICE_KEY");
        }
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.http = builder.requestFactory(factory)
                .baseUrl(config.supabaseUrl().replaceAll("/+$", "") + "/storage/v1")
                .defaultHeader("Authorization", "Bearer " + config.supabaseKey())
                .defaultHeader("apikey", config.supabaseKey())
                .build();
        this.bucket = config.supabaseBucket();
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        try {
            http.post().uri("/object/{bucket}/{key}", bucket, key)
                    .contentType(MediaType.parseMediaType(contentType))
                    .header("x-upsert", "true")
                    .body(bytes).retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            throw new ExternalServiceException("Media storage is not available right now");
        }
    }

    @Override
    public InputStream get(String key) {
        try {
            byte[] bytes = http.get().uri("/object/{bucket}/{key}", bucket, key).retrieve().body(byte[].class);
            return new ByteArrayInputStream(bytes == null ? new byte[0] : bytes);
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.BadRequest e) {
            throw new NotFoundException("File not found");
        } catch (RestClientException e) {
            throw new ExternalServiceException("Media storage is not available right now");
        }
    }

    @Override
    public void delete(String key) {
        try {
            http.delete().uri("/object/{bucket}/{key}", bucket, key).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // already gone
        } catch (RestClientException e) {
            throw new ExternalServiceException("Media storage is not available right now");
        }
    }

    @Override
    public String name() {
        return "supabase";
    }
}
