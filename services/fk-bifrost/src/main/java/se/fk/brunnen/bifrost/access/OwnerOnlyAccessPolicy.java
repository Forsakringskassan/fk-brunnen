package se.fk.brunnen.bifrost.access;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * The interim access rule of R1 (T1S-SEC-10). It is a hard-coded rule, a
 * known and temporary deviation from IF-SEC-10: R1 MUST NOT be used with
 * production personal data (T1S-SEC-12) and MUST NOT go to production until
 * OPA has replaced this class (T1S-SEC-13).
 *
 * <ul>
 *   <li>Any authenticated client may write. It becomes the owner of what it writes.</li>
 *   <li>A client may read only deliveries it owns.</li>
 *   <li>A client may list only its own deliveries.</li>
 * </ul>
 */
@ApplicationScoped
public class OwnerOnlyAccessPolicy implements AccessPolicy {

    @Override
    public AccessDecision decide(AccessInput input) {
        String caller = input.subject().clientId();
        return switch (input.action()) {
            case WRITE -> AccessDecision.allow();
            case READ -> caller.equals(input.resource().ownerClientId())
                    ? AccessDecision.allow()
                    : AccessDecision.deny();
            case LIST -> AccessDecision.allowOwnedBy(caller);
        };
    }
}
