package se.fk.brunnen.bifrost.access;

/**
 * Makes every access decision in the service, in one place (T1S-SEC-11). In R1
 * the only implementation is {@link OwnerOnlyAccessPolicy}; it is meant to be
 * replaced by a call to OPA (IF-SEC-10) without changes elsewhere.
 */
public interface AccessPolicy {

    AccessDecision decide(AccessInput input);
}
