package se.fk.brunnen.bifrost.support;

import jakarta.json.JsonObject;
import java.security.PrivateKey;
import java.security.Signature;
import se.fk.brunnen.bifrost.jsonld.Json;
import se.fk.brunnen.bifrost.jsonld.RdfCanonicalizer;
import se.fk.brunnen.bifrost.proof.Base58Btc;

/**
 * Signs documents with eddsa-rdfc-2022, as mimerklient does (IF-SIG-01). The
 * canonicalization it shares with the service is checked against the W3C test
 * vectors in W3cTestVectorTest.
 */
public final class TestSigner {

    private final RdfCanonicalizer canonicalizer;

    public TestSigner(RdfCanonicalizer canonicalizer) {
        this.canonicalizer = canonicalizer;
    }

    /** Adds one proof to an unsigned document. */
    public JsonObject sign(JsonObject unsigned, PrivateKey key, String verificationMethod, String created) {
        JsonObject proof = proof(unsigned, key, verificationMethod, created);
        return Json.provider().createObjectBuilder(unsigned).add("proof", proof).build();
    }

    /** Builds a proof for the given document (which must not carry the proof itself). */
    public JsonObject proof(JsonObject document, PrivateKey key, String verificationMethod, String created) {
        JsonObject config = Json.provider().createObjectBuilder()
                .add("type", "DataIntegrityProof")
                .add("cryptosuite", "eddsa-rdfc-2022")
                .add("created", created)
                .add("verificationMethod", verificationMethod)
                .add("proofPurpose", "assertionMethod")
                .build();
        return proof(document, config, key);
    }

    public JsonObject proof(JsonObject document, JsonObject proofConfig, PrivateKey key) {
        try {
            JsonObject withContext = Json.provider().createObjectBuilder(proofConfig)
                    .add("@context", document.get("@context")).build();
            byte[] proofHash = Json.sha256(canonicalizer.canonicalNQuads(withContext));
            byte[] documentHash = Json.sha256(canonicalizer.canonicalNQuads(document));
            byte[] data = new byte[64];
            System.arraycopy(proofHash, 0, data, 0, 32);
            System.arraycopy(documentHash, 0, data, 32, 32);
            Signature signer = Signature.getInstance("Ed25519");
            signer.initSign(key);
            signer.update(data);
            return Json.provider().createObjectBuilder(proofConfig)
                    .add("proofValue", "z" + Base58Btc.encode(signer.sign()))
                    .build();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
