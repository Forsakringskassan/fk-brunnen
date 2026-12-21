package se.fk.brunnen.bifrost.proof;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.json.JsonObject;
import org.junit.jupiter.api.Test;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;
import se.fk.brunnen.bifrost.jsonld.Json;
import se.fk.brunnen.bifrost.support.Documents;
import se.fk.brunnen.bifrost.support.TestKeys;
import se.fk.brunnen.bifrost.support.TestSigner;
import se.fk.brunnen.bifrost.support.UnitFixtures;

/** Proof verification (T1S-TST-01, DB-T1-40 to DB-T1-45, IF-SIG-05). */
class ProofVerifierTest {

    private final ProofVerifier verifier = UnitFixtures.verifier();
    private final TestSigner signer = new TestSigner(UnitFixtures.canonicalizer());
    private final JsonObject unsigned = Documents.version(Documents.newEntityIri(), 1).build();

    @Test
    void acceptsAProofByTheCaller() {
        verifier.verify(signA(unsigned), TestKeys.CLIENT_A);
    }

    @Test
    void rejectsADocumentWithoutProof() {
        assertProblem(ProblemType.PROOF_MISSING, unsigned, TestKeys.CLIENT_A);
    }

    @Test
    void rejectsAProofByAnotherClient() {
        JsonObject signed = signer.sign(unsigned, TestKeys.clientB(), TestKeys.CLIENT_B_METHOD, Documents.now());
        assertProblem(ProblemType.PROOF_INVALID, signed, TestKeys.CLIENT_A);
    }

    @Test
    void rejectsAKeyThatDoesNotMatchTheMethod() {
        JsonObject signed = signer.sign(unsigned, TestKeys.untrusted(), TestKeys.CLIENT_A_METHOD, Documents.now());
        assertProblem(ProblemType.PROOF_INVALID, signed, TestKeys.CLIENT_A);
    }

    @Test
    void rejectsAnUnknownVerificationMethod() {
        JsonObject signed = signer.sign(unsigned, TestKeys.clientA(), "https://example.com/unknown#key", Documents.now());
        assertProblem(ProblemType.PROOF_INVALID, signed, TestKeys.CLIENT_A);
    }

    @Test
    void rejectsAChangedDocument() {
        JsonObject changed = Json.provider().createObjectBuilder(signA(unsigned)).add("status", "rejected").build();
        assertProblem(ProblemType.PROOF_INVALID, changed, TestKeys.CLIENT_A);
    }

    @Test
    void rejectsAChangedProof() {
        JsonObject signed = signA(unsigned);
        JsonObject proof = Json.provider().createObjectBuilder(signed.getJsonObject("proof"))
                .add("created", "2020-01-01T00:00:00Z").build();
        JsonObject changed = Json.provider().createObjectBuilder(signed).add("proof", proof).build();
        assertProblem(ProblemType.PROOF_INVALID, changed, TestKeys.CLIENT_A);
    }

    @Test
    void rejectsAJcsCryptosuite() {
        JsonObject config = Json.provider().createObjectBuilder()
                .add("type", "DataIntegrityProof")
                .add("cryptosuite", "eddsa-jcs-2022")
                .add("created", Documents.now())
                .add("verificationMethod", TestKeys.CLIENT_A_METHOD)
                .add("proofPurpose", "assertionMethod")
                .build();
        JsonObject signed = Json.provider().createObjectBuilder(unsigned)
                .add("proof", signer.proof(unsigned, config, TestKeys.clientA())).build();
        assertProblem(ProblemType.PROOF_INVALID, signed, TestKeys.CLIENT_A);
    }

    @Test
    void acceptsAProofSetWithBothClients() {
        JsonObject proofA = signer.proof(unsigned, TestKeys.clientA(), TestKeys.CLIENT_A_METHOD, Documents.now());
        JsonObject proofB = signer.proof(unsigned, TestKeys.clientB(), TestKeys.CLIENT_B_METHOD, Documents.now());
        JsonObject signed = Json.provider().createObjectBuilder(unsigned)
                .add("proof", Json.provider().createArrayBuilder().add(proofA).add(proofB)).build();
        verifier.verify(signed, TestKeys.CLIENT_A);
        verifier.verify(signed, TestKeys.CLIENT_B);
    }

    @Test
    void acceptsAProofChain() {
        JsonObject first = Json.provider().createObjectBuilder(
                signer.proof(unsigned, TestKeys.clientA(), TestKeys.CLIENT_A_METHOD, Documents.now()))
                .add("id", "urn:uuid:7e7b2f4c-0b7c-4d7e-9a35-5f0a4f1f0001").build();
        // The proof id is part of the proof, so sign the first proof again with it.
        JsonObject firstConfig = Json.provider().createObjectBuilder(first).remove("proofValue").build();
        first = signer.proof(unsigned, firstConfig, TestKeys.clientA());

        JsonObject withFirst = Json.provider().createObjectBuilder(unsigned).add("proof", first).build();
        JsonObject secondConfig = Json.provider().createObjectBuilder()
                .add("type", "DataIntegrityProof")
                .add("cryptosuite", "eddsa-rdfc-2022")
                .add("created", Documents.now())
                .add("verificationMethod", TestKeys.CLIENT_B_METHOD)
                .add("proofPurpose", "assertionMethod")
                .add("previousProof", "urn:uuid:7e7b2f4c-0b7c-4d7e-9a35-5f0a4f1f0001")
                .build();
        JsonObject second = signer.proof(withFirst, secondConfig, TestKeys.clientB());

        JsonObject signed = Json.provider().createObjectBuilder(unsigned)
                .add("proof", Json.provider().createArrayBuilder().add(first).add(second)).build();
        verifier.verify(signed, TestKeys.CLIENT_B);
    }

    private JsonObject signA(JsonObject document) {
        return signer.sign(document, TestKeys.clientA(), TestKeys.CLIENT_A_METHOD, Documents.now());
    }

    private void assertProblem(ProblemType expected, JsonObject document, String caller) {
        ProblemException e = assertThrows(ProblemException.class, () -> verifier.verify(document, caller));
        assertEquals(expected, e.type(), e.detail());
    }
}
