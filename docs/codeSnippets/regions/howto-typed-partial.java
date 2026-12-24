static DataResult<List<String>> recentFiles(Dynamic<?> recent) {
    return Codecs.STRING.listOf().parse(recent)
            .promotePartial(message ->
                    System.out.println("Skipped: " + message));
}
