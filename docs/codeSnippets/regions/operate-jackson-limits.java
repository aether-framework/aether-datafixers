StreamReadConstraints limits = StreamReadConstraints.builder()
        .maxDocumentLength(1_000_000)
        .maxNestingDepth(50)
        .build();
ObjectMapper mapper = new ObjectMapper(
        JsonFactory.builder().streamReadConstraints(limits).build());
