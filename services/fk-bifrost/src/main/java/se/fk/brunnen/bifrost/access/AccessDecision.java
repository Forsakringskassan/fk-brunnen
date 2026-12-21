package se.fk.brunnen.bifrost.access;

import java.util.Optional;

/**
 * The result of an access decision. A list that is allowed can be limited to
 * the deliveries of one owner.
 */
public record AccessDecision(boolean allowed, Optional<String> restrictToOwner) {

    public static AccessDecision allow() {
        return new AccessDecision(true, Optional.empty());
    }

    public static AccessDecision allowOwnedBy(String owner) {
        return new AccessDecision(true, Optional.of(owner));
    }

    public static AccessDecision deny() {
        return new AccessDecision(false, Optional.empty());
    }
}
