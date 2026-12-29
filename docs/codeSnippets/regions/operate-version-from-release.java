static DataVersion dataVersionOf(String release) {
    return switch (release) {
        case "1.0", "1.1" -> new DataVersion(1);
        case "1.2" -> new DataVersion(2);
        default -> throw new IllegalArgumentException(
                "Unknown release in the settings: " + release);
    };
}
