package se.fk.brunnen.bifrost.write;

/** Metadata sent in the body of a write (module spec section 4.1). */
public record WriteMetadata(
        String producent,
        String publicerare,
        String korrelationsId,
        String mimerklientVersion,
        String mimerDatamodelsVersion) {
}
