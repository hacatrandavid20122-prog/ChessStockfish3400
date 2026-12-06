package com.chess.stockfish3400

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chess.stockfish3400.model.GameStatus
import com.chess.stockfish3400.model.PieceColor
import com.chess.stockfish3400.ui.ChessBoard
import com.chess.stockfish3400.ui.ChessViewModel
import com.chess.stockfish3400.ui.PromotionDialog

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ChessAppScreen()
            }
        }
    }
}

@Composable
fun ChessAppScreen(viewModel: ChessViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    var showNewGameDialog by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF161512)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Верхняя панель статуса движка
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Шахматы • Stockfish 3400",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val engineLabel = if (state.isStockfishNative) {
                            "Stockfish NNUE (~3400+ Elo) • Глубина ${state.engineDepth}"
                        } else {
                            "Резервный ИИ (добавьте libstockfish.so)"
                        }
                        Text(
                            text = engineLabel,
                            color = if (state.isStockfishNative) Color(0xFF81C784) else Color(0xFFFFB74D),
                            fontSize = 12.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .background(Color(0xFF2B2926), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = state.evalText,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Статус партии
                val statusText = when (state.gameStatus) {
                    GameStatus.PLAYING -> if (state.isEngineThinking) "Stockfish думает..." else {
                        if (state.turn == PieceColor.WHITE) "Ход белых" else "Ход чёрных"
                    }
                    GameStatus.CHECK -> "Шах! " + if (state.turn == PieceColor.WHITE) "Ход белых" else "Ход чёрных"
                    GameStatus.CHECKMATE -> "Мат! Победили " + if (state.turn == PieceColor.WHITE) "чёрные" else "белые"
                    GameStatus.STALEMATE -> "Пат — ничья"
                    GameStatus.DRAW_FIFTY_MOVE -> "Ничья (правило 50 ходов)"
                    GameStatus.DRAW_INSUFFICIENT_MATERIAL -> "Ничья (недостаточно фигур)"
                }

                Text(
                    text = statusText,
                    color = if (state.gameStatus == GameStatus.CHECKMATE) Color(0xFFFF5252) else Color(0xFFE0E0E0),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Шахматная доска (с поддержкой переворота)
            ChessBoard(
                board = state.board,
                isFlipped = state.isBoardFlipped,
                selectedSquare = state.selectedSquare,
                legalTargets = state.legalTargets,
                lastMove = state.lastMove,
                turn = state.turn,
                gameStatus = state.gameStatus,
                onSquareClick = viewModel::onSquareClick
            )

            // Нижняя панель: история ходов + кнопки управления
            Column {
                if (state.moveHistory.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF22201D), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(state.moveHistory) { idx, move ->
                            val prefix = if (idx % 2 == 0) "${idx / 2 + 1}. " else ""
                            Text(
                                text = "$prefix$move",
                                color = Color(0xFFCCCCCC),
                                fontSize = 13.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Выбор времени на ход Stockfish
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Думает ИИ:", color = Color(0xFFAAAAAA), fontSize = 12.sp)
                    listOf(1000L to "1с", 2000L to "2с", 4000L to "4с").forEach { (ms, label) ->
                        FilterChip(
                            selected = state.thinkTimeMs == ms,
                            onClick = { viewModel.setThinkTime(ms) },
                            label = { Text(label, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Главные кнопки (включая Перевернуть доску)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.flipBoard() },
                        modifier = Modifier.weight(1.3f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3E5C2C))
                    ) {
                        Icon(Icons.Default.FlipCameraAndroid, contentDescription = "Перевернуть доску")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Перевернуть", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { viewModel.undoMove() },
                        modifier = Modifier.weight(0.9f),
                        enabled = !state.isEngineThinking && state.moveHistory.isNotEmpty()
                    ) {
                        Icon(Icons.Default.Undo, contentDescription = "Отменить")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Назад", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { showNewGameDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Новая игра")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Новая", maxLines = 1)
                    }
                }
            }
        }
    }

    if (state.pendingPromotionFrom != null && state.pendingPromotionTo != null) {
        PromotionDialog(
            color = state.playerColor,
            onSelect = viewModel::confirmPromotion,
            onDismiss = viewModel::dismissPromotion
        )
    }

    if (showNewGameDialog) {
        AlertDialog(
            onDismissRequest = { showNewGameDialog = false },
            title = { Text("Новая партия") },
            text = { Text("Выберите цвет фигур:") },
            confirmButton = {
                TextButton(onClick = {
                    showNewGameDialog = false
                    viewModel.newGame(PieceColor.WHITE)
                }) { Text("Белые") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showNewGameDialog = false
                    viewModel.newGame(PieceColor.BLACK)
                }) { Text("Чёрные") }
            }
        )
    }
}
