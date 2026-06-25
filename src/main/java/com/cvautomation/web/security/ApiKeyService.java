package com.cvautomation.web.security;

import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class ApiKeyService {

    public String generateRawKey() {
        return UUID.randomUUID().toString();
    }

    public String hash(String rawKey) {
        return Sha256Hashing.hex(rawKey);
    }
}
