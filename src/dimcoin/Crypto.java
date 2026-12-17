package dimcoin;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import java.util.*;

final class Crypto {
    private static final HexFormat HEX = HexFormat.of();
    private Crypto() {}
    static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    static String hash(String s) { return HEX.formatHex(digest().digest(bytes(s))); }
    static String hex(byte[] b) { return HEX.formatHex(b); }
    static byte[] decode(String s) { return Base64.getDecoder().decode(s); }
    static String encode(byte[] b) { return Base64.getEncoder().encodeToString(b); }
    static KeyPair keys() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"));
            return g.generateKeyPair();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    static String address(String publicKey) { return hex(digest().digest(decode(publicKey))); }
    static String sign(String privateKey, String message) {
        try {
            PrivateKey key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(decode(privateKey)));
            Signature signer = Signature.getInstance("SHA256withECDSA");
            signer.initSign(key);
            signer.update(bytes(message));
            return encode(signer.sign());
        } catch (GeneralSecurityException e) { throw new IllegalArgumentException("Invalid private key", e); }
    }
    static boolean verify(String publicKey, String message, String signature) {
        try {
            PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(decode(publicKey)));
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(key);
            verifier.update(bytes(message));
            return verifier.verify(decode(signature));
        } catch (GeneralSecurityException | IllegalArgumentException e) { return false; }
    }
    static boolean validAddress(String s) { return s != null && s.matches("[0-9a-f]{64}"); }
    static boolean meets(byte[] hash, int difficulty) {
        for (int i = 0; i < difficulty / 2; i++) if (hash[i] != 0) return false;
        return difficulty % 2 == 0 || (hash[difficulty / 2] & 0xf0) == 0;
    }
    static String merkle(List<String> hashes) {
        if (hashes.isEmpty()) return hash("");
        List<String> level = new ArrayList<>(hashes);
        while (level.size() > 1) {
            List<String> next = new ArrayList<>();
            for (int i=0; i<level.size(); i+=2)
                next.add(hash(level.get(i) + level.get(Math.min(i+1, level.size()-1))));
            level = next;
        }
        return level.get(0);
    }
}
