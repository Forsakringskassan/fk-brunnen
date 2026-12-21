package se.fk.brunnen.bifrost.proof;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.HexFormat;

/** Reads Ed25519 public keys given as Multikey publicKeyMultibase values. */
public final class Ed25519Keys {

    /** Multicodec prefix for ed25519-pub (0xed, as a varint). */
    private static final byte[] MULTICODEC = {(byte) 0xed, 0x01};
    /** DER prefix of an Ed25519 SubjectPublicKeyInfo. */
    private static final byte[] SPKI_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");

    private Ed25519Keys() {
    }

    public static PublicKey fromMultibase(String multibase) {
        if (multibase == null || !multibase.startsWith("z")) {
            throw new IllegalArgumentException("publicKeyMultibase must be base58btc (prefix z)");
        }
        byte[] bytes = Base58Btc.decode(multibase.substring(1));
        if (bytes.length != 34 || bytes[0] != MULTICODEC[0] || bytes[1] != MULTICODEC[1]) {
            throw new IllegalArgumentException("publicKeyMultibase is not an Ed25519 Multikey");
        }
        byte[] spki = Arrays.copyOf(SPKI_PREFIX, SPKI_PREFIX.length + 32);
        System.arraycopy(bytes, 2, spki, SPKI_PREFIX.length, 32);
        try {
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(spki));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("publicKeyMultibase is not a valid Ed25519 key", e);
        }
    }
}
