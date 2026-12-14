package com.contentplanner.media;

import java.io.InputStream;

/** Where uploaded files are kept. Implementations: local disk (default) and Supabase Storage. */
public interface StorageService {

    void put(String key, byte[] bytes, String contentType);

    InputStream get(String key);

    void delete(String key);

    String name();
}
