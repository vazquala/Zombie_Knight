package com.example.zombieknight

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import com.example.zombieknight.game.Sound
import com.example.zombieknight.game.SoundLoader
import com.example.zombieknight.game.Texture
import com.example.zombieknight.ui.TextureStore
import java.util.concurrent.ConcurrentHashMap

class DrawableTextures(private val context: Context) : TextureStore {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    override fun get(path: Texture): ImageBitmap? = cache[path] ?: load(path)

    @SuppressLint("DiscouragedApi")
    private fun load(name: String): ImageBitmap? {
        val id = context.resources.getIdentifier(name, "drawable", context.packageName)
        if (id == 0) return null
        return ImageBitmap.imageResource(context.resources, id).also { cache[name] = it }
    }

    override fun preload(paths: List<Texture>) {
        for (p in paths) get(p)
    }
}

class AndroidSounds(private val context: Context) : SoundLoader {
    private val pool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val sampleIds = ConcurrentHashMap<String, Int>()
    private val players = mutableListOf<MediaPlayer>()

    override fun load(path: String, loop: Boolean): Sound = if (loop) Music(path) else Effect(path)

    private fun sampleId(path: String): Int = sampleIds.getOrPut(path) {
        context.assets.openFd(path).use { pool.load(it, 1) }
    }

    private inner class Effect(path: String) : Sound {
        private val id = sampleId(path)
        private var stream = 0
        private var started = false
        override fun play() {
            stream = pool.play(id, 1f, 1f, 1, 0, 1f)
            started = true
        }
        override fun stop() {
            pool.stop(stream)
            started = false
        }
        override fun pause() = pool.pause(stream)
        override fun resume() = pool.resume(stream)
        override val playing get() = started
    }

    private inner class Music(path: String) : Sound {
        private val player = MediaPlayer().apply {
            context.assets.openFd(path).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            isLooping = true
            prepare()
            players.add(this)
        }
        private var started = false
        override fun play() {
            player.seekTo(0)
            player.start()
            started = true
        }
        override fun stop() {
            if (player.isPlaying) player.pause()
            player.seekTo(0)
            started = false
        }
        override fun pause() {
            if (player.isPlaying) player.pause()
        }
        override fun resume() {
            player.start()
        }
        override val playing get() = started
    }

    fun release() {
        pool.release()
        players.forEach { it.release() }
        players.clear()
    }
}