package com.chess.stockfish3400.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chess.stockfish3400.model.*

private val LightSquareColor = Color(0xFFEEEED2)
private val DarkSquareColor = Color(0xFF769656)
private val SelectedSquareColor = Color(0xFFBACA44)
private val LastMoveLightColor = Color(0xFFF6F669)
private val LastMoveDarkColor = Color(0xFFBACA2B)
private val CheckColor = Color(0xFFE53935)

@Composable
fun ChessBoard(
    board: List<List<Piece?>>,
    isFlipped: Boolean,
    selectedSquare: Square?,
    legalTargets: Set<Square>,
    lastMove: Move?,
    turn: PieceColor,
    gameStatus: GameStatus,
    onSquareClick: (Square) -> Unit,
    modifier: Modifier = Modifier
) {
    if (board.size != 8) return

    // Порядок строк и столбцов зависит от переворота доски
    val rowIndices = if (isFlipped) (7 downTo 0).toList() else (0..7).toList()
    val colIndices = if (isFlipped) (7 downTo 0).toList() else (0..7).toList()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .border(2.dp, Color(0xFF2B2D30))
    ) {
        for (visualRow in 0..7) {
            val r = rowIndices[visualRow]
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (visualCol in 0..7) {
                    val c = colIndices[visualCol]
                    val sq = Square(r, c)
                    val piece = board[r][c]
                    val isLight = (r + c) % 2 == 0
                    val isSelected = sq == selectedSquare
                    val isLastMove = lastMove != null && (sq == lastMove.from || sq == lastMove.to)
                    val isKingInCheck = (gameStatus == GameStatus.CHECK || gameStatus == GameStatus.CHECKMATE) &&
                        piece?.type == PieceType.KING && piece.color == turn

                    val bgColor = when {
                        isKingInCheck -> CheckColor
                        isSelected -> SelectedSquareColor
                        isLastMove -> if (isLight) LastMoveLightColor else LastMoveDarkColor
                        isLight -> LightSquareColor
                        else -> DarkSquareColor
                    }

                    val coordColor = if (isLight) DarkSquareColor else LightSquareColor

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(bgColor)
                            .clickable { onSquareClick(sq) },
                        contentAlignment = Alignment.Center
                    ) {
                        // Координаты (ранг слева, вертикаль снизу) с учётом переворота
                        if (visualCol == 0) {
                            Text(
                                text = (8 - r).toString(),
                                color = coordColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 2.dp, top = 1.dp)
                            )
                        }
                        if (visualRow == 7) {
                            Text(
                                text = ('a' + c).toString(),
                                color = coordColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 2.dp, bottom = 1.dp)
                            )
                        }

                        // Фигура
                        if (piece != null) {
                            Text(
                                text = piece.type.symbol(piece.color),
                                fontSize = 34.sp,
                                color = if (piece.color == PieceColor.WHITE) Color(0xFFFFFFFF) else Color(0xFF111111)
                            )
                        }

                        // Индикатор возможного хода
                        if (sq in legalTargets) {
                            if (piece == null) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x55000000))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(3.dp)
                                        .border(3.dp, Color(0x66000000), CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PromotionDialog(
    color: PieceColor,
    onSelect: (PieceType) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Превращение пешки") },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT).forEach { type ->
                    TextButton(onClick = { onSelect(type) }) {
                        Text(text = type.symbol(color), fontSize = 32.sp)
                    }
                }
            }
        },
        confirmButton = {}
    )
}
