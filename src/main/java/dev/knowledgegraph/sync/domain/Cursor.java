package dev.knowledgegraph.sync.domain;

/** Mac이 어디까지 받았는지 나타낸다. DB를 다시 만들면 epoch이 바뀌어 옛 커서를 구별할 수 있다. */
public record Cursor(String epoch, long change) {

    public static Cursor parse(String value) {
        int separator = value.lastIndexOf('.');
        if (separator < 1) {
            throw new IllegalArgumentException("커서 형식이 아닙니다");
        }
        try {
            return new Cursor(value.substring(0, separator), Long.parseUnsignedLong(value.substring(separator + 1)));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("커서 형식이 아닙니다", e);
        }
    }

    public boolean isValidFor(Cursor latest) {
        return epoch.equals(latest.epoch) && change >= 0 && change <= latest.change;
    }

    @Override
    public String toString() {
        return epoch + "." + change;
    }
}
