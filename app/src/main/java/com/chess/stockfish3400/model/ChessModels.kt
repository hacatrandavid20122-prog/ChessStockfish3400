package com.chess.stockfish3400.model

enum class PieceColor {
    WHITE, BLACK;

    fun opposite(): PieceColor = if (this == WHITE) BLACK else WHITE
}

enum class PieceType(
    val whiteSymbol: String,
    val blackSymbol: String,
    val value: Int,
    val fenChar: Char
) {
    PAWN("♙", "♟", 100, 'p'),
    KNIGHT("♘", "♞", 320, 'n'),
    BISHOP("♗", "♝", 330, 'b'),
    ROOK("♖", "♜", 500, 'r'),
    QUEEN("♕", "♛", 900, 'q'),
    KING("♔", "♚", 20000, 'k');

    fun symbol(color: PieceColor): String =
        if (color == PieceColor.WHITE) whiteSymbol else blackSymbol
}

data class Piece(
    val color: PieceColor,
    val type: PieceType
) {
    fun toFenChar(): Char =
        if (color == PieceColor.WHITE) type.fenChar.uppercaseChar() else type.fenChar

    companion object {
        fun fromFenChar(c: Char): Piece? {
            val color = if (c.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
            val type = PieceType.entries.find { it.fenChar == c.lowercaseChar() } ?: return null
            return Piece(color, type)
        }
    }
}

data class Square(val row: Int, val col: Int) {
    fun isValid(): Boolean = row in 0..7 && col in 0..7

    fun toAlgebraic(): String {
        val file = ('a' + col)
        val rank = (8 - row)
        return "$file$rank"
    }

    companion object {
        fun fromAlgebraic(str: String): Square? {
            if (str.length < 2) return null
            val col = str[0] - 'a'
            val row = 8 - (str[1] - '0')
            val sq = Square(row, col)
            return if (sq.isValid()) sq else null
        }
    }
}

data class Move(
    val from: Square,
    val to: Square,
    val promotion: PieceType? = null,
    val isCastling: Boolean = false,
    val isEnPassant: Boolean = false
) {
    fun toUci(): String {
        val promo = when (promotion) {
            PieceType.QUEEN -> "q"
            PieceType.ROOK -> "r"
            PieceType.BISHOP -> "b"
            PieceType.KNIGHT -> "n"
            else -> ""
        }
        return "${from.toAlgebraic()}${to.toAlgebraic()}$promo"
    }
}

enum class GameStatus {
    PLAYING,
    CHECK,
    CHECKMATE,
    STALEMATE,
    DRAW_FIFTY_MOVE,
    DRAW_INSUFFICIENT_MATERIAL
}
