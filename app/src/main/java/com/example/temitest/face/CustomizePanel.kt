package com.example.temitest.face

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.temitest.ui.preview.TemiPreview
import com.example.temitest.ui.theme.TemiTestTheme

// Colours from Steph's sketch.
private val PageColor = Color(0xFFFFFBF5)     // warm off-white
private val PillColor = Color.White            // pills and tiles
private val SoftBorder = Color(0xFFE8E2D8)    // so white still shows on the off-white page
private val SelectedColor = Color(0xFF1B1B1B) // selected pill / tile outline
private val ConfirmFill = Color(0xFFE3F9C8)
private val ConfirmOutline = Color(0xFF2E6B2E)

/**
 * The Customize page (Steph's sketch): the live face on the left; category pills and a grid of
 * options on the right; "randomize" bottom-left and "confirm" bottom-right.
 * Changes are a draft until confirm. Back discards them.
 */
@Composable
fun CustomizePanel(
    parts: ExpressionParts,
    background: Color,
    identity: FaceIdentity,
    onConfirm: (FaceIdentity) -> Unit,
    onClose: () -> Unit,
) {
    var draft by remember { mutableStateOf(identity) }
    var category by remember { mutableStateOf(Trait.HAIR) }
    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageColor)
            .clickable(enabled = false) {} // don't let taps reach the face underneath
            .padding(horizontal = 48.dp, vertical = 40.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            // Live preview.
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(FACE_ASPECT)
                    .clip(RoundedCornerShape(32.dp))
                    .align(Alignment.CenterVertically),
            ) {
                FaceView(parts, draft, background)
            }

            // Category pills and the options grid.
            Column(Modifier.weight(0.8f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Trait.entries.forEach { trait ->
                        Pill(
                            text = trait.label,
                            fill = if (trait == category) SelectedColor else PillColor,
                            textColor = if (trait == category) Color.White else Color.Black,
                            onClick = { category = trait },
                        )
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(category.options()) { option ->
                        Tile(selected = option.isSelected(draft), onClick = { draft = option.apply(draft) }) {
                            if (option.parts.isEmpty()) {
                                Text("None", fontSize = 22.sp)
                            } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                // One thumbnail, or several side by side (e.g. freckles + mole).
                                Row(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    option.parts.forEach { (layer, name) ->
                                        FaceAssets.thumbnail(layer, name)?.let {
                                            Image(
                                                painter = painterResource(it),
                                                contentDescription = name,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                                option.caption?.let { Text(it, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp)) }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.padding(top = 24.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Pill("randomize", PillColor, Color.Black, onClick = { draft = FaceIdentity.random() })
            Spacer(Modifier.weight(1f))
            Pill("confirm", ConfirmFill, Color.Black, outline = ConfirmOutline, onClick = { onConfirm(draft) })
        }
    }
}

/** A rounded pill button with a big touch target. */
@Composable
private fun Pill(text: String, fill: Color, textColor: Color, outline: Color? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(fill)
            .border(BorderStroke(if (outline != null) 2.dp else 1.dp, outline ?: SoftBorder), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = textColor, fontSize = 24.sp, maxLines = 1, softWrap = false) }
}

/** One option in the grid: a light grey square, outlined when selected. */
@Composable
private fun Tile(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(PillColor)
            .border(if (selected) BorderStroke(4.dp, SelectedColor) else BorderStroke(1.dp, SoftBorder), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@TemiPreview
@Composable
fun CustomizePanelPreview() = TemiTestTheme {
    CustomizePanel(
        parts = Expression.UNSURE.parts,
        background = backgroundFor(Expression.UNSURE),
        identity = FaceIdentity(nose = "front_rectangle", hair = "saggy", freckles = "dots"),
        onConfirm = {}, onClose = {},
    )
}
