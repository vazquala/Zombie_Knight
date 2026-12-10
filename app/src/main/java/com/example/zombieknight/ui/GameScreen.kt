package com.example.zombieknight.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ImageCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.zombieknight.game.Action
import com.example.zombieknight.game.Assets
import com.example.zombieknight.game.Entity
import com.example.zombieknight.game.HudState
import com.example.zombieknight.game.Input
import com.example.zombieknight.game.World
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

private const val TICK_NANOS = 1_000_000_000L / 60
private val GREEN = Color(25, 200, 25)
class GameFonts(val pixel: FontFamily, val title: FontFamily)

@Composable
fun GameScreen(world: World, input: Input, textures: TextureStore, fonts: GameFonts) {
    var hud by remember { mutableStateOf(world.game.hud()) }
    var frame by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }

    val level by produceState<ImageBitmap?>(initialValue = null, textures) {
        value = withContext(Dispatchers.IO) {
            textures.preload(Assets.everything())
            renderLevel(world, textures)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        input.releaseAll()
        if (!world.game.paused) world.game.pauseGame("Paused", "Tap or press Enter to continue...", null)
    }

    LaunchedEffect(world) {
        var last = withFrameNanos { it }
        runCatching { focusRequester.requestFocus() }
        var carry = 0L
        while (true) {
            withFrameNanos { now ->
                carry += min(now - last, 250_000_000L)
                last = now
                while (carry >= TICK_NANOS) {
                    world.step()
                    carry -= TICK_NANOS
                }
                val next = world.game.hud()
                if (next != hud) hud = next
                frame++
            }
        }
    }

    Stage { scale ->
        Canvas(
            Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent { event -> handleKey(event, input) }
                .pointerInput(world, input) { touchZones(world, input) }
        ) {
            frame   // read here, so this Canvas is redrawn every frame
            withTransform({ scale(scale.px, scale.px, pivot = Offset.Zero) }) {
                val surface = ComposeSurface(this, textures)
                // The level is 177 pictures that never move: one bitmap, one draw.
                val painted = level
                if (painted != null) drawImage(painted, filterQuality = FilterQuality.None)
                else world.drawLevel(surface)
                world.drawActors(surface)
            }
        }
        Hud(hud, scale, fonts)
        if (!hud.paused) TouchHints(scale, fonts)
        if (hud.paused) Overlay(hud.mainText, if (level != null) hud.subText else "Loading...", scale, fonts)
    }
}

private fun renderLevel(world: World, textures: TextureStore): ImageBitmap {
    val image = ImageBitmap(Entity.WINDOW_WIDTH.toInt(), Entity.WINDOW_HEIGHT.toInt())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, ImageCanvas(image), Size(Entity.WINDOW_WIDTH, Entity.WINDOW_HEIGHT)) {
        world.drawLevel(ComposeSurface(this, textures))
    }
    return image
}

class GameScale(val px: Float, val gp: (Float) -> Dp, val sp: (Float) -> TextUnit)

@Composable
fun Stage(content: @Composable BoxScope.(GameScale) -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.aspectRatio(Entity.WINDOW_WIDTH / Entity.WINDOW_HEIGHT)) {
            val px = constraints.maxWidth / Entity.WINDOW_WIDTH   // screen pixels per game pixel
            val density = LocalDensity.current
            val scale = GameScale(
                px = px,
                gp = { v -> with(density) { (v * px).toDp() } },
                sp = { v -> with(density) { (v * px).toSp() } },
            )
            content(scale)
        }
    }
}

private fun handleKey(event: KeyEvent, input: Input): Boolean {
    val action = when (event.key) {
        Key.DirectionLeft, Key.A -> Action.MOVE_LEFT
        Key.DirectionRight, Key.D -> Action.MOVE_RIGHT
        Key.Spacebar -> Action.JUMP
        Key.DirectionUp, Key.W -> Action.FIRE
        Key.Enter, Key.NumPadEnter -> Action.ACCEPT
        else -> return false
    }
    when (event.type) {
        KeyEventType.KeyDown -> input.pressAction(action)
        KeyEventType.KeyUp -> input.releaseAction(action)
        else -> return false
    }
    return true
}

private suspend fun PointerInputScope.touchZones(world: World, input: Input) {
    awaitPointerEventScope {
        val active = mutableMapOf<PointerId, Action>()
        while (true) {
            val event = awaitPointerEvent()
            for (change in event.changes) {
                val zone = zoneFor(change.position, size)
                val was = active[change.id]
                if (change.pressed) {
                    if (was == null) {
                        if (world.game.paused) {
                            input.pressAction(Action.ACCEPT)
                            input.releaseAction(Action.ACCEPT)
                            active[change.id] = Action.ACCEPT
                        } else if (zone != null) {
                            input.pressAction(zone)
                            active[change.id] = zone
                        }
                    } else if (was != Action.ACCEPT && zone != was) {
                        input.releaseAction(was)
                        if (zone != null) {
                            input.pressAction(zone)
                            active[change.id] = zone
                        } else {
                            active.remove(change.id)
                        }
                    }
                } else if (was != null) {
                    if (was != Action.ACCEPT) input.releaseAction(was)
                    active.remove(change.id)
                }
            }
        }
    }
}

private fun zoneFor(p: Offset, size: IntSize): Action? {
    val w = size.width.toFloat()
    val h = size.height.toFloat()
    return when {
        p.x < w * 0.2f -> Action.MOVE_LEFT
        p.x < w * 0.4f -> Action.MOVE_RIGHT
        p.x > w * 0.6f -> if (p.y > h / 2) Action.JUMP else Action.FIRE
        else -> null
    }
}

private fun hudStyle(font: FontFamily, size: TextUnit, color: Color) = TextStyle(
    fontFamily = font,
    fontSize = size,
    lineHeight = size,
    color = color,
)

@Composable
fun BoxScope.Hud(hud: HudState, scale: GameScale, fonts: GameFonts) {
    val gp = scale.gp
    val small = hudStyle(fonts.pixel, scale.sp(24f), Color.White)
    Text("Score: ${hud.score}", Modifier.align(Alignment.TopStart).offset(gp(10f), gp(686f)), style = small)
    Text("Health: ${hud.health}", Modifier.align(Alignment.TopStart).offset(gp(10f), gp(711f)), style = small)
    Text("Zombie Knight", Modifier.align(Alignment.TopCenter).offset(y = gp(676f)), style = hudStyle(fonts.title, scale.sp(48f), GREEN))
    Text("Night: ${hud.night}", Modifier.align(Alignment.TopEnd).offset(-gp(10f), gp(686f)), style = small)
    Text("Sunrise In: ${hud.sunrise}", Modifier.align(Alignment.TopEnd).offset(-gp(10f), gp(711f)), style = small)
}

@Composable
fun BoxScope.TouchHints(scale: GameScale, fonts: GameFonts) {
    val hint = hudStyle(fonts.pixel, scale.sp(28f), Color.White.copy(alpha = 0.35f))
    val nudge = 28.dp   // precise placement is not the point of these
    Box(Modifier.fillMaxSize()) {
        Text("<  LEFT", Modifier.align(Alignment.CenterStart), style = hint)
        Text("RIGHT  >", Modifier.align(Alignment.Center).offset(x = -nudge), style = hint)
        Text("SWORD", Modifier.align(Alignment.TopEnd).offset(y = nudge * 3), style = hint)
        Text("JUMP", Modifier.align(Alignment.BottomEnd).offset(y = -nudge * 3), style = hint)
    }
}

@Composable
fun Overlay(mainText: String, subText: String, scale: GameScale, fonts: GameFonts) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Text(mainText, Modifier.align(Alignment.TopCenter).offset(y = scale.gp(328f)), style = hudStyle(fonts.title, scale.sp(48f), GREEN))
        Text(subText, Modifier.align(Alignment.TopCenter).offset(y = scale.gp(392f)), style = hudStyle(fonts.title, scale.sp(48f), Color.White))
    }
}