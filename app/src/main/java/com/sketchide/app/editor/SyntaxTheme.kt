package com.sketchide.app.editor

/** Syntax colours chosen for contrast on light and dark surfaces (including dynamic colour). */
object SyntaxTheme {
    fun color(type: TokenType, dark: Boolean): Int = if (dark) when (type) {
        TokenType.KEYWORD -> 0xFFFF9E64.toInt()
        TokenType.STRING -> 0xFF9ECE6A.toInt()
        TokenType.COMMENT -> 0xFF8E9AAF.toInt()
        TokenType.NUMBER -> 0xFF7DCFFF.toInt()
        TokenType.ANNOTATION -> 0xFFE0AF68.toInt()
        TokenType.TYPE -> 0xFFBB9AF7.toInt()
        TokenType.FUNCTION -> 0xFF7AA2F7.toInt()
        TokenType.TAG -> 0xFFF7768E.toInt()
        TokenType.ATTRIBUTE -> 0xFFE0AF68.toInt()
        TokenType.ATTR_VALUE -> 0xFF9ECE6A.toInt()
    } else when (type) {
        TokenType.KEYWORD -> 0xFF0033B3.toInt()
        TokenType.STRING -> 0xFF0B6E1E.toInt()
        TokenType.COMMENT -> 0xFF6B6F76.toInt()
        TokenType.NUMBER -> 0xFF1750EB.toInt()
        TokenType.ANNOTATION -> 0xFF8A6D00.toInt()
        TokenType.TYPE -> 0xFF7A3E9D.toInt()
        TokenType.FUNCTION -> 0xFF00627A.toInt()
        TokenType.TAG -> 0xFFB0173F.toInt()
        TokenType.ATTRIBUTE -> 0xFF7A5200.toInt()
        TokenType.ATTR_VALUE -> 0xFF0B6E1E.toInt()
    }

    /** Fixed editor colours used when the syntax theme overrides the app theme. */
    fun background(dark: Boolean): Int = if (dark) 0xFF1A1B26.toInt() else 0xFFFBFBFD.toInt()
    fun text(dark: Boolean): Int = if (dark) 0xFFC0CAF5.toInt() else 0xFF1B1B1F.toInt()
    fun gutterText(dark: Boolean): Int = if (dark) 0xFF6B7394.toInt() else 0xFF8A8D96.toInt()
}
