package com.chess.stockfish3400.engine

import com.chess.stockfish3400.model.*
import kotlin.math.abs

data class GameSnapshot(
    val board: Array<Array<Piece?>>,
    val turn: PieceColor,
    val whiteKingCastle: Boolean,
    val whiteQueenCastle: Boolean,
    val blackKingCastle: Boolean,
    val blackQueenCastle: Boolean,
    val enPassantTarget: Square?,
    val halfMoveClock: Int,
    val fullMoveNumber: Int,
    val lastMove: Move?
)

class ChessGame {
    var board: Array<Array<Piece?>> = Array(8) { arrayOfNulls(8) }
        private set
    var turn: PieceColor = PieceColor.WHITE
        private set
    var whiteKingCastle: Boolean = true
        private set
    var whiteQueenCastle: Boolean = true
        private set
    var blackKingCastle: Boolean = true
        private set
    var blackQueenCastle: Boolean = true
        private set
    var enPassantTarget: Square? = null
        private set
    var halfMoveClock: Int = 0
        private set
    var fullMoveNumber: Int = 1
        private set
    var lastMove: Move? = null
        private set

    private val history = mutableListOf<GameSnapshot>()
    val moveList = mutableListOf<String>()

    init {
        reset()
    }

    fun reset() {
        fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")
        history.clear()
        moveList.clear()
        lastMove = null
    }

    fun fromFen(fen: String) {
        val parts = fen.trim().split(" ")
        board = Array(8) { arrayOfNulls(8) }
        val rows = parts[0].split("/")
        for (r in 0..7) {
            var c = 0
            for (ch in rows[r]) {
                if (ch.isDigit()) {
                    c += ch.digitToInt()
                } else {
                    board[r][c] = Piece.fromFenChar(ch)
                    c++
                }
            }
        }
        turn = if (parts.getOrNull(1) == "b") PieceColor.BLACK else PieceColor.WHITE
        val castling = parts.getOrNull(2) ?: "-"
        whiteKingCastle = 'K' in castling
        whiteQueenCastle = 'Q' in castling
        blackKingCastle = 'k' in castling
        blackQueenCastle = 'q' in castling
        val ep = parts.getOrNull(3) ?: "-"
        enPassantTarget = if (ep == "-") null else Square.fromAlgebraic(ep)
        halfMoveClock = parts.getOrNull(4)?.toIntOrNull() ?: 0
        fullMoveNumber = parts.getOrNull(5)?.toIntOrNull() ?: 1
    }

    fun toFen(): String {
        val sb = StringBuilder()
        for (r in 0..7) {
            var empty = 0
            for (c in 0..7) {
                val p = board[r][c]
                if (p == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(p.toFenChar())
                }
            }
            if (empty > 0) sb.append(empty)
            if (r < 7) sb.append('/')
        }
        sb.append(if (turn == PieceColor.WHITE) " w " else " b ")
        val castling = buildString {
            if (whiteKingCastle) append('K')
            if (whiteQueenCastle) append('Q')
            if (blackKingCastle) append('k')
            if (blackQueenCastle) append('q')
        }.ifEmpty { "-" }
        sb.append(castling)
        sb.append(' ')
        sb.append(enPassantTarget?.toAlgebraic() ?: "-")
        sb.append(" $halfMoveClock $fullMoveNumber")
        return sb.toString()
    }

    fun copyBoard(): Array<Array<Piece?>> =
        Array(8) { r -> Array(8) { c -> board[r][c] } }

    fun getPiece(sq: Square): Piece? =
        if (sq.isValid()) board[sq.row][sq.col] else null

    fun undoLastMove(): Boolean {
        if (history.isEmpty()) return false
        val snap = history.removeAt(history.lastIndex)
        board = snap.board
        turn = snap.turn
        whiteKingCastle = snap.whiteKingCastle
        whiteQueenCastle = snap.whiteQueenCastle
        blackKingCastle = snap.blackKingCastle
        blackQueenCastle = snap.blackQueenCastle
        enPassantTarget = snap.enPassantTarget
        halfMoveClock = snap.halfMoveClock
        fullMoveNumber = snap.fullMoveNumber
        lastMove = snap.lastMove
        if (moveList.isNotEmpty()) moveList.removeAt(moveList.lastIndex)
        return true
    }

    fun makeMove(move: Move, recordHistory: Boolean = true): Boolean {
        val legal = getLegalMoves(turn).find {
            it.from == move.from && it.to == move.to && it.promotion == move.promotion
        } ?: return false

        if (recordHistory) {
            history.add(
                GameSnapshot(
                    board = copyBoard(),
                    turn = turn,
                    whiteKingCastle = whiteKingCastle,
                    whiteQueenCastle = whiteQueenCastle,
                    blackKingCastle = blackKingCastle,
                    blackQueenCastle = blackQueenCastle,
                    enPassantTarget = enPassantTarget,
                    halfMoveClock = halfMoveClock,
                    fullMoveNumber = fullMoveNumber,
                    lastMove = lastMove
                )
            )
            moveList.add(legal.toUci())
        }

        executeMoveRaw(legal)
        lastMove = legal
        return true
    }

    fun makeUciMove(uci: String): Boolean {
        if (uci.length < 4) return false
        val from = Square.fromAlgebraic(uci.substring(0, 2)) ?: return false
        val to = Square.fromAlgebraic(uci.substring(2, 4)) ?: return false
        val promo = when (uci.getOrNull(4)?.lowercaseChar()) {
            'q' -> PieceType.QUEEN
            'r' -> PieceType.ROOK
            'b' -> PieceType.BISHOP
            'n' -> PieceType.KNIGHT
            else -> null
        }
        return makeMove(Move(from, to, promo))
    }

    private fun executeMoveRaw(move: Move) {
        val piece = board[move.from.row][move.from.col] ?: return
        val captured = board[move.to.row][move.to.col]

        halfMoveClock = if (piece.type == PieceType.PAWN || captured != null || move.isEnPassant) {
            0
        } else {
            halfMoveClock + 1
        }

        board[move.from.row][move.from.col] = null

        if (move.isEnPassant) {
            val capturedRow = move.from.row
            board[capturedRow][move.to.col] = null
        }

        if (move.isCastling) {
            if (move.to.col == 6) {
                board[move.from.row][5] = board[move.from.row][7]
                board[move.from.row][7] = null
            } else if (move.to.col == 2) {
                board[move.from.row][3] = board[move.from.row][0]
                board[move.from.row][0] = null
            }
        }

        val placedPiece = if (move.promotion != null) {
            Piece(piece.color, move.promotion)
        } else {
            piece
        }
        board[move.to.row][move.to.col] = placedPiece

        // Обновление прав рокировки
        if (piece.type == PieceType.KING) {
            if (piece.color == PieceColor.WHITE) {
                whiteKingCastle = false
                whiteQueenCastle = false
            } else {
                blackKingCastle = false
                blackQueenCastle = false
            }
        }
        if (move.from == Square(7, 7) || move.to == Square(7, 7)) whiteKingCastle = false
        if (move.from == Square(7, 0) || move.to == Square(7, 0)) whiteQueenCastle = false
        if (move.from == Square(0, 7) || move.to == Square(0, 7)) blackKingCastle = false
        if (move.from == Square(0, 0) || move.to == Square(0, 0)) blackQueenCastle = false

        // Поле взятия на проходе
        enPassantTarget = if (piece.type == PieceType.PAWN && abs(move.to.row - move.from.row) == 2) {
            Square((move.from.row + move.to.row) / 2, move.from.col)
        } else {
            null
        }

        if (turn == PieceColor.BLACK) {
            fullMoveNumber++
        }
        turn = turn.opposite()
    }

    fun getLegalMovesForSquare(sq: Square): List<Move> {
        val piece = getPiece(sq) ?: return emptyList()
        if (piece.color != turn) return emptyList()
        return getLegalMoves(turn).filter { it.from == sq }
    }

    fun getLegalMoves(color: PieceColor): List<Move> {
        val pseudo = generatePseudoLegalMoves(color)
        val legal = mutableListOf<Move>()
        for (move in pseudo) {
            val savedBoard = copyBoard()
            val savedTurn = turn
            val savedWKC = whiteKingCastle
            val savedWQC = whiteQueenCastle
            val savedBKC = blackKingCastle
            val savedBQC = blackQueenCastle
            val savedEp = enPassantTarget
            val savedHalf = halfMoveClock
            val savedFull = fullMoveNumber

            executeMoveRaw(move)
            val inCheck = isKingInCheck(color)

            board = savedBoard
            turn = savedTurn
            whiteKingCastle = savedWKC
            whiteQueenCastle = savedWQC
            blackKingCastle = savedBKC
            blackQueenCastle = savedBQC
            enPassantTarget = savedEp
            halfMoveClock = savedHalf
            fullMoveNumber = savedFull

            if (!inCheck) legal.add(move)
        }
        return legal
    }

    fun isKingInCheck(color: PieceColor): Boolean {
        val kingSq = findKing(color) ?: return false
        return isSquareAttacked(kingSq, color.opposite())
    }

    fun getGameStatus(): GameStatus {
        val legal = getLegalMoves(turn)
        val inCheck = isKingInCheck(turn)
        if (legal.isEmpty()) {
            return if (inCheck) GameStatus.CHECKMATE else GameStatus.STALEMATE
        }
        if (halfMoveClock >= 100) return GameStatus.DRAW_FIFTY_MOVE
        if (isInsufficientMaterial()) return GameStatus.DRAW_INSUFFICIENT_MATERIAL
        return if (inCheck) GameStatus.CHECK else GameStatus.PLAYING
    }

    private fun isInsufficientMaterial(): Boolean {
        val pieces = mutableListOf<Piece>()
        for (r in 0..7) for (c in 0..7) {
            board[r][c]?.let { if (it.type != PieceType.KING) pieces.add(it) }
        }
        if (pieces.isEmpty()) return true
        if (pieces.size == 1 && (pieces[0].type == PieceType.KNIGHT || pieces[0].type == PieceType.BISHOP)) {
            return true
        }
        return false
    }

    private fun findKing(color: PieceColor): Square? {
        for (r in 0..7) {
            for (c in 0..7) {
                val p = board[r][c]
                if (p != null && p.color == color && p.type == PieceType.KING) {
                    return Square(r, c)
                }
            }
        }
        return null
    }

    private fun isSquareAttacked(sq: Square, byColor: PieceColor): Boolean {
        // Атака пешками
        val pawnRow = if (byColor == PieceColor.WHITE) sq.row + 1 else sq.row - 1
        for (dc in listOf(-1, 1)) {
            val pSq = Square(pawnRow, sq.col + dc)
            val p = getPiece(pSq)
            if (p != null && p.color == byColor && p.type == PieceType.PAWN) return true
        }

        // Атака конями
        val knightOffsets = listOf(
            -2 to -1, -2 to 1, -1 to -2, -1 to 2,
            1 to -2, 1 to 2, 2 to -1, 2 to 1
        )
        for ((dr, dc) in knightOffsets) {
            val p = getPiece(Square(sq.row + dr, sq.col + dc))
            if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) return true
        }

        // Атака королем
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val p = getPiece(Square(sq.row + dr, sq.col + dc))
            if (p != null && p.color == byColor && p.type == PieceType.KING) return true
        }

        // Линейные фигуры (ладья/ферзь)
        val orthoDirs = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        for ((dr, dc) in orthoDirs) {
            var r = sq.row + dr
            var c = sq.col + dc
            while (r in 0..7 && c in 0..7) {
                val p = board[r][c]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) {
                        return true
                    }
                    break
                }
                r += dr
                c += dc
            }
        }

        // Диагональные фигуры (слон/ферзь)
        val diagDirs = listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
        for ((dr, dc) in diagDirs) {
            var r = sq.row + dr
            var c = sq.col + dc
            while (r in 0..7 && c in 0..7) {
                val p = board[r][c]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) {
                        return true
                    }
                    break
                }
                r += dr
                c += dc
            }
        }
        return false
    }

    private fun generatePseudoLegalMoves(color: PieceColor): List<Move> {
        val moves = mutableListOf<Move>()
        for (r in 0..7) {
            for (c in 0..7) {
                val piece = board[r][c] ?: continue
                if (piece.color != color) continue
                val from = Square(r, c)
                when (piece.type) {
                    PieceType.PAWN -> addPawnMoves(from, color, moves)
                    PieceType.KNIGHT -> addKnightMoves(from, color, moves)
                    PieceType.BISHOP -> addSlidingMoves(from, color, listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1), moves)
                    PieceType.ROOK -> addSlidingMoves(from, color, listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1), moves)
                    PieceType.QUEEN -> addSlidingMoves(
                        from, color,
                        listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1),
                        moves
                    )
                    PieceType.KING -> addKingMoves(from, color, moves)
                }
            }
        }
        return moves
    }

    private fun addPawnMoves(from: Square, color: PieceColor, moves: MutableList<Move>) {
        val dir = if (color == PieceColor.WHITE) -1 else 1
        val startRow = if (color == PieceColor.WHITE) 6 else 1
        val promoRow = if (color == PieceColor.WHITE) 0 else 7

        val oneStep = Square(from.row + dir, from.col)
        if (oneStep.isValid() && getPiece(oneStep) == null) {
            if (oneStep.row == promoRow) {
                for (pt in listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)) {
                    moves.add(Move(from, oneStep, promotion = pt))
                }
            } else {
                moves.add(Move(from, oneStep))
                val twoStep = Square(from.row + 2 * dir, from.col)
                if (from.row == startRow && getPiece(twoStep) == null) {
                    moves.add(Move(from, twoStep))
                }
            }
        }

        for (dc in listOf(-1, 1)) {
            val capSq = Square(from.row + dir, from.col + dc)
            if (!capSq.isValid()) continue
            val target = getPiece(capSq)
            if (target != null && target.color != color) {
                if (capSq.row == promoRow) {
                    for (pt in listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)) {
                        moves.add(Move(from, capSq, promotion = pt))
                    }
                } else {
                    moves.add(Move(from, capSq))
                }
            } else if (capSq == enPassantTarget) {
                moves.add(Move(from, capSq, isEnPassant = true))
            }
        }
    }

    private fun addKnightMoves(from: Square, color: PieceColor, moves: MutableList<Move>) {
        val offsets = listOf(
            -2 to -1, -2 to 1, -1 to -2, -1 to 2,
            1 to -2, 1 to 2, 2 to -1, 2 to 1
        )
        for ((dr, dc) in offsets) {
            val to = Square(from.row + dr, from.col + dc)
            if (!to.isValid()) continue
            val target = getPiece(to)
            if (target == null || target.color != color) {
                moves.add(Move(from, to))
            }
        }
    }

    private fun addSlidingMoves(
        from: Square,
        color: PieceColor,
        dirs: List<Pair<Int, Int>>,
        moves: MutableList<Move>
    ) {
        for ((dr, dc) in dirs) {
            var r = from.row + dr
            var c = from.col + dc
            while (r in 0..7 && c in 0..7) {
                val to = Square(r, c)
                val target = board[r][c]
                if (target == null) {
                    moves.add(Move(from, to))
                } else {
                    if (target.color != color) moves.add(Move(from, to))
                    break
                }
                r += dr
                c += dc
            }
        }
    }

    private fun addKingMoves(from: Square, color: PieceColor, moves: MutableList<Move>) {
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val to = Square(from.row + dr, from.col + dc)
            if (!to.isValid()) continue
            val target = getPiece(to)
            if (target == null || target.color != color) {
                moves.add(Move(from, to))
            }
        }

        // Рокировка
        val row = if (color == PieceColor.WHITE) 7 else 0
        if (from == Square(row, 4) && !isSquareAttacked(from, color.opposite())) {
            val canKingSide = if (color == PieceColor.WHITE) whiteKingCastle else blackKingCastle
            if (canKingSide &&
                board[row][5] == null && board[row][6] == null &&
                !isSquareAttacked(Square(row, 5), color.opposite()) &&
                !isSquareAttacked(Square(row, 6), color.opposite())
            ) {
                moves.add(Move(from, Square(row, 6), isCastling = true))
            }
            val canQueenSide = if (color == PieceColor.WHITE) whiteQueenCastle else blackQueenCastle
            if (canQueenSide &&
                board[row][1] == null && board[row][2] == null && board[row][3] == null &&
                !isSquareAttacked(Square(row, 3), color.opposite()) &&
                !isSquareAttacked(Square(row, 2), color.opposite())
            ) {
                moves.add(Move(from, Square(row, 2), isCastling = true))
            }
        }
    }
}
