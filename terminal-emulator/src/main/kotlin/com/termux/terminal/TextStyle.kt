package com.termux.terminal

/**
 *
 * Encodes effects, foreground and background colors into a 64 bit long, which are stored for each cell in a terminal
 * row in [TerminalRow.mStyle].
 *
 *
 * The bit layout is:
 *
 * - 16 flags (11 currently used).
 * - 24 for foreground color (only 9 first bits if a color index).
 * - 24 for background color (only 9 first bits if a color index).
 */
class TextStyle {

    companion object {
        const val CHARACTER_ATTRIBUTE_BOLD = 1
        const val CHARACTER_ATTRIBUTE_ITALIC = 1 shl 1
        const val CHARACTER_ATTRIBUTE_UNDERLINE = 1 shl 2
        const val CHARACTER_ATTRIBUTE_BLINK = 1 shl 3
        const val CHARACTER_ATTRIBUTE_INVERSE = 1 shl 4
        const val CHARACTER_ATTRIBUTE_INVISIBLE = 1 shl 5
        const val CHARACTER_ATTRIBUTE_STRIKETHROUGH = 1 shl 6

        /**
         * The selective erase control functions (DECSED and DECSEL) can only erase characters defined as erasable.
         *
         * This bit is set if DECSCA (Select Character Protection Attribute) has been used to define the characters that
         * come after it as erasable from the screen.
         */
        const val CHARACTER_ATTRIBUTE_PROTECTED = 1 shl 7

        /** Dim colors. Also known as faint or half intensity. */
        const val CHARACTER_ATTRIBUTE_DIM = 1 shl 8

        /** If true (24-bit) color is used for the cell for foreground. */
        private const val CHARACTER_ATTRIBUTE_TRUECOLOR_FOREGROUND = 1 shl 9

        /** If true (24-bit) color is used for the cell for foreground. */
        private const val CHARACTER_ATTRIBUTE_TRUECOLOR_BACKGROUND = 1 shl 10

        /** If true, character represents a [TerminalBitmap] slice, not text. */
        const val TERMINAL_BITMAP = 1 shl 15

        const val COLOR_INDEX_FOREGROUND = 256
        const val COLOR_INDEX_BACKGROUND = 257
        const val COLOR_INDEX_CURSOR = 258

        /** The 256 standard color entries and the three special (foreground, background and cursor) ones. */
        const val NUM_INDEXED_COLORS = 259

        /** Normal foreground and background colors and no effects. */
        internal val NORMAL: Long = encode(COLOR_INDEX_FOREGROUND, COLOR_INDEX_BACKGROUND, 0)

        fun encode(foreColor: Int, backColor: Int, effect: Int): Long {
            var result = (effect and 0b111111111).toLong()
            if ((0xff000000.toInt() and foreColor) == 0xff000000.toInt()) {
                // 24-bit color.
                result = result or CHARACTER_ATTRIBUTE_TRUECOLOR_FOREGROUND.toLong() or ((foreColor and 0x00ffffff).toLong() shl 40)
            } else {
                // Indexed color.
                result = result or ((foreColor and 0b111111111).toLong() shl 40)
            }
            if ((0xff000000.toInt() and backColor) == 0xff000000.toInt()) {
                // 24-bit color.
                result = result or CHARACTER_ATTRIBUTE_TRUECOLOR_BACKGROUND.toLong() or ((backColor and 0x00ffffff).toLong() shl 16)
            } else {
                // Indexed color.
                result = result or ((backColor and 0b111111111).toLong() shl 16)
            }

            return result
        }

        fun decodeForeColor(style: Long): Int {
            return if ((style and CHARACTER_ATTRIBUTE_TRUECOLOR_FOREGROUND.toLong()) == 0L) {
                ((style ushr 40) and 0b111111111).toInt()
            } else {
                0xff000000.toInt() or ((style ushr 40) and 0x00ffffff).toInt()
            }
        }

        fun decodeBackColor(style: Long): Int {
            return if ((style and CHARACTER_ATTRIBUTE_TRUECOLOR_BACKGROUND.toLong()) == 0L) {
                ((style ushr 16) and 0b111111111).toInt()
            } else {
                0xff000000.toInt() or ((style ushr 16) and 0x00ffffff).toInt()
            }
        }

        fun decodeEffect(style: Long): Int {
            return (style and 0b11111111111).toInt()
        }

        fun encodeTerminalBitmap(num: Int, x: Int, y: Int): Long {
            return (x.toLong() shl 48) or (y.toLong() shl 32) or (num.toLong() shl 16) or TERMINAL_BITMAP.toLong()
        }

        fun isTerminalBitmap(style: Long): Boolean {
            return (style and TERMINAL_BITMAP.toLong()) != 0L
        }

        /* The bitmap num, x or y could have value `0`, so only return value (especially `0`) if bitmap bit is set. */

        fun getTerminalBitmapNum(style: Long): Int {
            return if ((style and TERMINAL_BITMAP.toLong()) != 0L) (style and 0xffff0000L).toInt() shr 16 else -1
        }

        fun getTerminalBitmapX(style: Long): Int {
            return if ((style and TERMINAL_BITMAP.toLong()) != 0L) ((style shr 48) and 0xfff).toInt() else -1
        }

        fun getTerminalBitmapY(style: Long): Int {
            return if ((style and TERMINAL_BITMAP.toLong()) != 0L) ((style shr 32) and 0xfff).toInt() else -1
        }
    }
}
