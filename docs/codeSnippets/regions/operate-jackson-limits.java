StreamReadConstraints limits = StreamReadConstraints.builder()
        .maxDocumentLength(100_000)
        .maxNestingDepth(20)
        .build();
ObjectMapper mapper = new ObjectMapper(
        JsonFactory.builder().streamReadConstraints(limits).build());
