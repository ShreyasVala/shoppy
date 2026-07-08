package com.shoppy.user.config;

import org.springframework.core.io.Resource;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** Parses PEM files (PKCS#8 private / X.509 public) into RSA key objects. */
public final class KeyUtil {

    private KeyUtil() {}

    public static RSAPublicKey publicKey(Resource pem) throws Exception {
        byte[] der = decode(pem, "PUBLIC KEY");
        return (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(der));
    }

    public static RSAPrivateKey privateKey(Resource pem) throws Exception {
        byte[] der = decode(pem, "PRIVATE KEY");
        return (RSAPrivateKey) KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static byte[] decode(Resource pem, String type) throws Exception {
        String content = new String(pem.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(content);
    }
}
