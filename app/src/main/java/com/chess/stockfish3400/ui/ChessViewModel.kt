package com.chess.stockfish3400.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chess.stockfish3400.engine.ChessGame
import com.chess.stockfish3400.engine.StockfishEngine
import com.chess.stockfish3400.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChessUiState(
    val board: List<List<Piece?>> = emptyList(),
    val turn: PieceColor = PieceColor.WHITE,
    val playerColor: PieceColor = PieceColor.WHITE,
    val isBoardFlipped: Boolean = false,
    val selectedSquare: Square? = null,
    val legalTargets: Set<Square> = emptySet(),
    val lastMove: Move? = null,
    val moveHistory: List<String> = emptyList(),
    val gameStatus: GameStatus = GameStatus.PLAYING,
    val evalText: String = "0.00",
    val engineDepth: Int = 0,
    val isEngineThinking: Boolean = false,
    val isStockfishNative: Boolean = false,
    val thinkTimeMs: Long = 2000L,
    val pendingPromotionFrom: Square? = null,
    val pendingPromotionTo: Square? = null
)

class ChessViewModel(application: Application) : AndroidViewModel(application) {
    private val game = ChessGame()
    private val engine = StockfishEngine(application)
    private var engineJob: Job? = null

    private val _uiState = MutableStateFlow(ChessUiState())
    val uiState: StateFlow<ChessUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val started = engine.start()
            _uiState.update { it.copy(isStockfishNative = started || engine.isNativeAvailable) }
        }
        syncState()
    }

    fun flipBoard() {
        _uiState.update { it.copy(isBoardFlipped = !it.isBoardFlipped) }
    }

    fun setThinkTime(ms: Long) {
        _uiState.update { it.copy(thinkTimeMs = ms) }
    }

    fun newGame(playAs: PieceColor) {
        engineJob?.cancel()
        game.reset()
        _uiState.update {
            it.copy(
                playerColor = playAs,
                isBoardFlipped = (playAs == PieceColor.BLACK),
                selectedSquare = null,
                legalTargets = emptySet(),
                evalText = "0.00",
                engineDepth = 0,
                isEngineThinking = false,
                pendingPromotionFrom = null,
                pendingPromotionTo = null
            )
        }
        syncState()
        if (playAs == PieceColor.BLACK) {
            triggerEngineMove()
        }
    }

    fun undoMove() {
        if (_uiState.value.isEngineThinking) return
        // Отменяем ход ИИ и ход игрока
        val undone1 = game.undoLastMove()
        val undone2 = if (game.turn != _uiState.value.playerColor) game.undoLastMove() else false
        if (undone1 || undone2) {
            _uiState.update { it.copy(selectedSquare = null, legalTargets = emptySet()) }
            syncState()
        }
    }

    fun onSquareClick(sq: Square) {
        val state = _uiState.value
        if (state.isEngineThinking) return
        if (state.gameStatus != GameStatus.PLAYING && state.gameStatus != GameStatus.CHECK) return
        if (game.turn != state.playerColor) return

        val selected = state.selectedSquare
        if (selected != null && sq in state.legalTargets) {
            val legalMoves = game.getLegalMovesForSquare(selected).filter { it.to == sq }
            if (legalMoves.any { it.promotion != null }) {
                _uiState.update {
                    it.copy(pendingPromotionFrom = selected, pendingPromotionTo = sq)
                }
                return
            }
            val move = legalMoves.firstOrNull() ?: return
            if (game.makeMove(move)) {
                _uiState.update { it.copy(selectedSquare = null, legalTargets = emptySet()) }
                syncState()
                val status = game.getGameStatus()
                if (status == GameStatus.PLAYING || status == GameStatus.CHECK) {
                    triggerEngineMove()
                }
            }
            return
        }

        val clickedPiece = game.getPiece(sq)
        if (clickedPiece != null && clickedPiece.color == state.playerColor) {
            val targets = game.getLegalMovesForSquare(sq).map { it.to }.toSet()
            _uiState.update { it.copy(selectedSquare = sq, legalTargets = targets) }
        } else {
            _uiState.update { it.copy(selectedSquare = null, legalTargets = emptySet()) }
        }
    }

    fun confirmPromotion(pieceType: PieceType) {
        val state = _uiState.value
        val from = state.pendingPromotionFrom ?: return
        val to = state.pendingPromotionTo ?: return
        if (game.makeMove(Move(from, to, promotion = pieceType))) {
            _uiState.update {
                it.copy(
                    selectedSquare = null,
                    legalTargets = emptySet(),
                    pendingPromotionFrom = null,
                    pendingPromotionTo = null
                )
            }
            syncState()
            val status = game.getGameStatus()
            if (status == GameStatus.PLAYING || status == GameStatus.CHECK) {
                triggerEngineMove()
            }
        }
    }

    fun dismissPromotion() {
        _uiState.update { it.copy(pendingPromotionFrom = null, pendingPromotionTo = null) }
    }

    private fun triggerEngineMove() {
        engineJob?.cancel()
        engineJob = viewModelScope.launch {
            _uiState.update { it.copy(isEngineThinking = true) }
            val result = engine.findBestMove(game.toFen(), _uiState.value.thinkTimeMs, game)
            result.bestMoveUci?.let { uci ->
                game.makeUciMove(uci)
            }
            _uiState.update {
                it.copy(
                    isEngineThinking = false,
                    evalText = result.evalText,
                    engineDepth = result.depth,
                    isStockfishNative = result.isNativeStockfish
                )
            }
            syncState()
        }
    }

    private fun syncState() {
        val boardList = game.board.map { row -> row.toList() }
        _uiState.update {
            it.copy(
                board = boardList,
                turn = game.turn,
                lastMove = game.lastMove,
                moveHistory = game.moveList.toList(),
                gameStatus = game.getGameStatus()
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        engine.stop()
    }
}
