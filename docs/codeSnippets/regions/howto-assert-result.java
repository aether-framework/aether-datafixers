DataResult<Integer> size = Codecs.INT.parse(GsonOps.INSTANCE,
        new JsonPrimitive(14));
assertThat(size).isSuccess().hasValue(14);

DataResult<Integer> text = Codecs.INT.parse(
        GsonOps.INSTANCE, new JsonPrimitive("large"));
assertThat(text).isError().hasErrorMessageContaining("Not a number");
