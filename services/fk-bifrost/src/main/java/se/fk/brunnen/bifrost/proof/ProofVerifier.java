package se.fk.brunnen.bifrost.proof;

import com.apicatalog.jsonld.JsonLdError;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonValue;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;
import se.fk.brunnen.bifrost.jsonld.Json;
import se.fk.brunnen.bifrost.jsonld.RdfCanonicalizer;

/**
 * Verifies the Data Integrity proofs on a document (DB-T1-40 to DB-T1-45,
 * IF-SIG-05), using the {@code eddsa-rdfc-2022} cryptosuite from Data
 * Integrity EdDSA Cryptosuites v1.0.
 *
 * <p>Every proof must verify with a trusted verification method, and at least
 * one of them must belong to the caller, so one application cannot sign as
 * another.
 */
@ApplicationScoped
public class ProofVerifier {

    public static final String PROOF_TYPE = "DataIntegrityProof";
    public static final String CRYPTOSUITE = "eddsa-rdfc-2022";
    public static final String PROOF_PURPOSE = "assertionMethod";

    private final RdfCanonicalizer canonicalizer;
    private final VerificationMethodRegistry registry;
    private final Clock clock;

    public ProofVerifier(RdfCanonicalizer canonicalizer, VerificationMethodRegistry registry, Clock clock) {
        this.canonicalizer = canonicalizer;
        this.registry = registry;
        this.clock = clock;
    }

    public void verify(JsonObject document, String callerClientId) {
        List<JsonObject> proofs = proofs(document);
        JsonObject unsecured = Json.provider().createObjectBuilder(document).remove("proof").build();

        boolean callerSigned = false;
        for (JsonObject proof : proofs) {
            VerificationMethodRegistry.Method method = verifyOne(document, unsecured, proof, proofs);
            callerSigned |= method.clientId().equals(callerClientId);
        }
        if (!callerSigned) {
            throw invalid("no proof is made with a verification method that belongs to the caller");
        }
    }

    private VerificationMethodRegistry.Method verifyOne(
            JsonObject document, JsonObject unsecured, JsonObject proof, List<JsonObject> all) {
        if (!PROOF_TYPE.equals(Json.string(proof, "type").orElse(null))) {
            throw invalid("proof type must be " + PROOF_TYPE);
        }
        if (!CRYPTOSUITE.equals(Json.string(proof, "cryptosuite").orElse(null))) {
            throw invalid("proof cryptosuite must be " + CRYPTOSUITE);
        }
        if (!PROOF_PURPOSE.equals(Json.string(proof, "proofPurpose").orElse(null))) {
            throw invalid("proofPurpose must be " + PROOF_PURPOSE);
        }
        dateTime(proof, "created").orElseThrow(() -> invalid("proof created must be an xsd:dateTime"));
        dateTime(proof, "expires").ifPresent(expires -> {
            if (expires.toInstant().isBefore(clock.instant())) {
                throw invalid("proof has expired");
            }
        });
        String methodId = Json.string(proof, "verificationMethod")
                .orElseThrow(() -> invalid("proof verificationMethod is missing"));
        VerificationMethodRegistry.Method method = registry.find(methodId)
                .orElseThrow(() -> invalid("proof verificationMethod is not trusted: " + methodId));
        byte[] signature = proofValue(proof);

        // Proof configuration: the proof without proofValue, in the document's context.
        JsonObject proofConfig = Json.provider().createObjectBuilder(proof)
                .remove("proofValue")
                .add("@context", document.get("@context"))
                .build();
        // A proof in a chain also covers the proofs it follows (previousProof).
        JsonObject secured = withPreviousProofs(unsecured, proof, all);

        byte[] hashData;
        try {
            byte[] proofHash = Json.sha256(canonicalizer.canonicalNQuads(proofConfig));
            byte[] documentHash = Json.sha256(canonicalizer.canonicalNQuads(secured));
            hashData = new byte[proofHash.length + documentHash.length];
            System.arraycopy(proofHash, 0, hashData, 0, proofHash.length);
            System.arraycopy(documentHash, 0, hashData, proofHash.length, documentHash.length);
        } catch (JsonLdError e) {
            throw invalid("the document or proof could not be canonicalized: " + e.getCode());
        }

        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(method.publicKey());
            verifier.update(hashData);
            if (!verifier.verify(signature)) {
                throw invalid("proof signature does not verify");
            }
        } catch (GeneralSecurityException e) {
            throw invalid("proof signature does not verify");
        }
        return method;
    }

    private static List<JsonObject> proofs(JsonObject document) {
        JsonValue value = document.get("proof");
        if (value == null) {
            throw new ProblemException(ProblemType.PROOF_MISSING, "the document has no proof");
        }
        List<JsonObject> proofs = new ArrayList<>();
        if (value.getValueType() == JsonValue.ValueType.OBJECT) {
            proofs.add(value.asJsonObject());
        } else if (value.getValueType() == JsonValue.ValueType.ARRAY) {
            for (JsonValue entry : value.asJsonArray()) {
                if (entry.getValueType() != JsonValue.ValueType.OBJECT) {
                    throw invalid("proof must be an object or a list of objects");
                }
                proofs.add(entry.asJsonObject());
            }
        } else {
            throw invalid("proof must be an object or a list of objects");
        }
        if (proofs.isEmpty()) {
            throw new ProblemException(ProblemType.PROOF_MISSING, "the document has no proof");
        }
        return proofs;
    }

    private static JsonObject withPreviousProofs(JsonObject unsecured, JsonObject proof, List<JsonObject> all) {
        JsonValue previous = proof.get("previousProof");
        if (previous == null) {
            return unsecured;
        }
        Set<String> ids = new HashSet<>();
        if (previous.getValueType() == JsonValue.ValueType.STRING) {
            ids.add(((jakarta.json.JsonString) previous).getString());
        } else if (previous.getValueType() == JsonValue.ValueType.ARRAY) {
            for (JsonValue id : previous.asJsonArray()) {
                if (id.getValueType() != JsonValue.ValueType.STRING) {
                    throw invalid("previousProof must be a proof id or a list of proof ids");
                }
                ids.add(((jakarta.json.JsonString) id).getString());
            }
        } else {
            throw invalid("previousProof must be a proof id or a list of proof ids");
        }
        JsonArrayBuilder matching = Json.provider().createArrayBuilder();
        int found = 0;
        for (JsonObject candidate : all) {
            if (Json.string(candidate, "id").filter(ids::contains).isPresent()) {
                matching.add(candidate);
                found++;
            }
        }
        if (found != ids.size()) {
            throw invalid("previousProof names a proof that is not in the document");
        }
        JsonObjectBuilder builder = Json.provider().createObjectBuilder(unsecured);
        return builder.add("proof", matching).build();
    }

    private static byte[] proofValue(JsonObject proof) {
        String value = Json.string(proof, "proofValue").orElseThrow(() -> invalid("proofValue is missing"));
        if (!value.startsWith("z")) {
            throw invalid("proofValue must be base58btc (prefix z)");
        }
        try {
            byte[] signature = Base58Btc.decode(value.substring(1));
            if (signature.length != 64) {
                throw invalid("proofValue is not an Ed25519 signature");
            }
            return signature;
        } catch (IllegalArgumentException e) {
            throw invalid("proofValue must be base58btc (prefix z)");
        }
    }

    private static java.util.Optional<OffsetDateTime> dateTime(JsonObject proof, String name) {
        if (!proof.containsKey(name)) {
            return java.util.Optional.empty();
        }
        String text = Json.string(proof, name).orElseThrow(() -> invalid("proof " + name + " must be an xsd:dateTime"));
        try {
            return java.util.Optional.of(OffsetDateTime.parse(text));
        } catch (DateTimeParseException e) {
            throw invalid("proof " + name + " must be an xsd:dateTime");
        }
    }

    private static ProblemException invalid(String detail) {
        return new ProblemException(ProblemType.PROOF_INVALID, detail);
    }
}
