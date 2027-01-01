package rs.sep.plugin.crypto.service;

public sealed class AttemptException extends RuntimeException {

    private AttemptException(String message) {
        super(message);
    }

    public static final class Conflict extends AttemptException {
        public Conflict() {
            super("Attempt already exists with different data");
        }
    }

    public static final class Rejected extends AttemptException {
        public Rejected(String message) {
            super(message);
        }
    }
}
