public final class JavaOps implements DynamicOps<Object> {

    public static final JavaOps INSTANCE = new JavaOps();

    private static final Object EMPTY = new Object() {
        @Override public String toString() { return "null"; }
    };

    private JavaOps() {
    }

    @Override public Object empty() { return EMPTY; }
    @Override public Object createString(String value) { return value; }
    @Override public Object createInt(int value) { return value; }
    @Override public Object createLong(long value) { return value; }
    @Override public Object createFloat(float value) { return value; }
    @Override public Object createDouble(double value) { return value; }
    @Override public Object createByte(byte value) { return value; }
    @Override public Object createShort(short value) { return value; }
    @Override public Object createBoolean(boolean value) { return value; }
    @Override public Object createNumeric(Number value) { return value; }
