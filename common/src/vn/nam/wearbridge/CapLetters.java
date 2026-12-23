package vn.nam.wearbridge;

/** The letters of the caller's name. The phone has the fonts, and the watch gets the chosen one as a file. */
record CapLetters(Font font, Weight weight, Size size, Ink ink) {
    static final CapLetters DEFAULT = new CapLetters(Font.SYSTEM, Weight.BOLD, Size.STANDARD, Ink.AUTO);

    enum Font {
        SYSTEM("system"),
        ROUND("round"),
        SERIF("serif"),
        SCRIPT("script");

        final String id;
        Font(String id) {
            this.id = id;
        }
    }

    enum Weight {
        REGULAR("regular", 400), MEDIUM("medium", 550), BOLD("bold", 700);

        final String id;
        final int value;
        Weight(String id, int value) {
            this.id = id;
            this.value = value;
        }
    }

    /** In sp. A name that does not fit gets smaller letters in every size. */
    enum Size {
        SMALL("small", 20), STANDARD("standard", 24), LARGE("large", 29);

        final String id;
        final int sp;
        Size(String id, int sp) {
            this.id = id;
            this.sp = sp;
        }
    }

    enum Ink {
        /** The colour that belongs to the background. */
        AUTO("auto", 0),
        WHITE("white", 0xffffffff), YELLOW("yellow", 0xffffe27a), BLACK("black", 0xff14181c);

        final String id;
        final int color;
        Ink(String id, int color) {
            this.id = id;
            this.color = color;
        }
    }

    CapLetters with(Font next) {
        return new CapLetters(next, weight, size, ink);
    }

    CapLetters with(Weight next) {
        return new CapLetters(font, next, size, ink);
    }

    CapLetters with(Size next) {
        return new CapLetters(font, weight, next, ink);
    }

    CapLetters with(Ink next) {
        return new CapLetters(font, weight, size, next);
    }
}
