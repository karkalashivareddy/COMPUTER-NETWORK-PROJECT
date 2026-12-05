package ai.netsentinel.backend.common;

public final class Exceptions {

    private Exceptions() {
    }

    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String message) {
            super(message);
        }
    }

    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }

    public static class ForbiddenOperationException extends RuntimeException {
        public ForbiddenOperationException(String message) {
            super(message);
        }
    }

    public static class LabUnavailableException extends RuntimeException {
        public LabUnavailableException(String message) {
            super(message);
        }
    }

    public static class DependencyUnavailableException extends RuntimeException {
        private final String dependency;

        public DependencyUnavailableException(String dependency, String message, Throwable cause) {
            super(message, cause);
            this.dependency = dependency;
        }

        public String dependency() {
            return dependency;
        }
    }
}
