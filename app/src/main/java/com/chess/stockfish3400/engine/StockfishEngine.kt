package com.chess.stockfish3400.engine

import android.content.Context
import com.chess.stockfish3400.model.Move
import com.chess.stockfish3400.model.PieceColor
import com.chess.stockfish3400.model.PieceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import kotlin.math.max
import kotlin.math.min

data class EngineResult(
    val bestMoveUci: String?,
    val evalText: String,
    val depth: Int,
    val isNativeStockfish: Boolean
)

/**
 * Мост к движку Stockfish по протоколу UCI.
 * При наличии нативного бинарника libstockfish.so в jniLibs запускает Stockfish на полной силе (~3400+ Elo, Skill Level 20, NNUE).
 * Если бинарник ещё не добавлен, использует встроенный резервный Alpha-Beta движок на Kotlin.
 */
class StockfishEngine(private val context: Context) {

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    val isNativeAvailable: Boolean
        get() = findStockfishBinary()?.canExecute() == true

    private fun findStockfishBinary(): File? {
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val file = File(nativeDir, "libstockfish.so")
        return if (file.exists()) file else null
    }

    suspend fun start(): Boolean = withContext(Dispatchers.IO) {
        if (process != null) return@withContext true
        val bin = findStockfishBinary() ?: return@withContext false
        if (!bin.canExecute()) {
            bin.setExecutable(true)
        }
        return@withContext try {
            val pb = ProcessBuilder(bin.absolutePath)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
            reader = BufferedReader(InputStreamReader(proc.inputStream))

            sendCommand("uci")
            waitForToken("uciok")

            // Максимальная сила Stockfish (~3400-3600 Elo)
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
            sendCommand("setoption name UCI_LimitStrength value false")
            sendCommand("setoption name Skill Level value 20")
            sendCommand("setoption name Threads value $threads")
            sendCommand("setoption name Hash value 128")
            sendCommand("isready")
            waitForToken("readyok")
            true
        } catch (e: Exception) {
            stop()
            false
        }
    }

    suspend fun findBestMove(fen: String, moveTimeMs: Long, game: ChessGame): EngineResult =
        withContext(Dispatchers.IO) {
            if (process != null || start()) {
                try {
                    sendCommand("ucinewgame")
                    sendCommand("isready")
                    waitForToken("readyok")
                    sendCommand("position fen $fen")
                    sendCommand("go movetime $moveTimeMs")

                    var bestMove: String? = null
                    var lastEval = "0.00"
                    var lastDepth = 0
                    val isBlackTurn = fen.split(" ").getOrNull(1) == "b"

                    while (true) {
                        val line = reader?.readLine() ?: break
                        if (line.startsWith("info ")) {
                            parseDepth(line)?.let { lastDepth = it }
                            parseScore(line, isBlackTurn)?.let { lastEval = it }
                        } else if (line.startsWith("bestmove ")) {
                            bestMove = line.split(" ").getOrNull(1)
                            break
                        }
                    }

                    if (bestMove != null && bestMove != "(none)") {
                        return@withContext EngineResult(
                            bestMoveUci = bestMove,
                            evalText = lastEval,
                            depth = lastDepth,
                            isNativeStockfish = true
                        )
                    }
                } catch (_: Exception) {
                    stop()
                }
            }

            // Резервный встроенный ИИ, если libstockfish.so не добавлен в jniLibs
            val fallback = FallbackAlphaBeta.findBestMove(game, depth = 3)
            return@withContext EngineResult(
                bestMoveUci = fallback.first?.toUci(),
                evalText = String.format("%+.2f", fallback.second / 100.0),
                depth = 3,
                isNativeStockfish = false
            )
        }

    private fun sendCommand(cmd: String) {
        writer?.apply {
            write(cmd)
            newLine()
            flush()
        }
    }

    private fun waitForToken(token: String) {
        while (true) {
            val line = reader?.readLine() ?: break
            if (line.contains(token)) break
        }
    }

    private fun parseDepth(line: String): Int? {
        val tokens = line.split(" ")
        val idx = tokens.indexOf("depth")
        return if (idx != -1 && idx + 1 < tokens.size) tokens[idx + 1].toIntOrNull() else null
    }

    private fun parseScore(line: String, isBlackTurn: Boolean): String? {
        val tokens = line.split(" ")
        val idx = tokens.indexOf("score")
        if (idx == -1 || idx + 2 >= tokens.size) return null
        val type = tokens[idx + 1]
        val rawVal = tokens[idx + 2].toIntOrNull() ?: return null
        val signedVal = if (isBlackTurn) -rawVal else rawVal
        return when (type) {
            "cp" -> String.format("%+.2f", signedVal / 100.0)
            "mate" -> if (signedVal > 0) "M$signedVal" else "-M${-signedVal}"
            else -> null
        }
    }

    fun stop() {
        try {
            sendCommand("quit")
        } catch (_: Exception) {
        }
        process?.destroy()
        process = null
        writer = null
        reader = null
    }
}

private object FallbackAlphaBeta {
    fun findBestMove(game: ChessGame, depth: Int): Pair<Move?, Int> {
        val fen = game.toFen()
        val sim = ChessGame().apply { fromFen(fen) }
        val maximizing = sim.turn == PieceColor.WHITE
        val moves = sim.getLegalMoves(sim.turn)
        if (moves.isEmpty()) return null to 0

        var bestMove = moves.first()
        var bestScore = if (maximizing) Int.MIN_VALUE else Int.MAX_VALUE

        for (move in moves) {
            val copy = ChessGame().apply { fromFen(fen) }
            copy.makeMove(move, recordHistory = false)
            val score = alphaBeta(copy, depth - 1, Int.MIN_VALUE + 1, Int.MAX_VALUE - 1, !maximizing)
            if (maximizing && score > bestScore) {
                bestScore = score
                bestMove = move
            } else if (!maximizing && score < bestScore) {
                bestScore = score
                bestMove = move
            }
        }
        return bestMove to bestScore
    }

    private fun alphaBeta(game: ChessGame, depth: Int, alpha: Int, beta: Int, maximizing: Boolean): Int {
        val moves = game.getLegalMoves(game.turn)
        if (moves.isEmpty()) {
            return if (game.isKingInCheck(game.turn)) {
                if (maximizing) -100000 - depth else 100000 + depth
            } else 0
        }
        if (depth == 0) return evaluateBoard(game)

        val fen = game.toFen()
        var a = alpha
        var b = beta

        if (maximizing) {
            var maxEval = Int.MIN_VALUE
            for (move in moves) {
                val copy = ChessGame().apply { fromFen(fen) }
                copy.makeMove(move, recordHistory = false)
                val ev = alphaBeta(copy, depth - 1, a, b, false)
                maxEval = max(maxEval, ev)
                a = max(a, ev)
                if (b <= a) break
            }
            return maxEval
        } else {
            var minEval = Int.MAX_VALUE
            for (move in moves) {
                val copy = ChessGame().apply { fromFen(fen) }
                copy.makeMove(move, recordHistory = false)
                val ev = alphaBeta(copy, depth - 1, a, b, true)
                minEval = min(minEval, ev)
                b = min(b, ev)
                if (b <= a) break
            }
            return minEval
        }
    }

    private fun evaluateBoard(game: ChessGame): Int {
        var score = 0
        for (r in 0..7) {
            for (c in 0..7) {
                val p = game.board[r][c] ?: continue
                val centerBonus = (3.5 - kotlin.math.abs(3.5 - r) - kotlin.math.abs(3.5 - c)).toInt() * 5
                val value = p.type.value + if (p.type != PieceType.KING) centerBonus else 0
                score += if (p.color == PieceColor.WHITE) value else -value
            }
        }
        return score
    }
}
