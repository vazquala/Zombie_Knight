package com.example.zombieknight.game
import com.example.zombieknight.game.Type.*

class World(val input: Input) {

    // 23 rows of 40 columns, 32 pixels each. Every cell starts EMPTY; makeMap fills in the few that are not.
    val tileMap = Array(ROWS) { Array(COLS) { EMPTY } }

    // The world: one list per kind of thing.
    val tiles = mutableListOf<Tile>()
    val platforms = mutableListOf<Tile>()
    val portals = mutableListOf<Portal>()
    val zombies = mutableListOf<Zombie>()
    val bullets = mutableListOf<Bullet>()
    val rubies = mutableListOf<Ruby>()
    lateinit var rubyMaker: RubyMaker
    lateinit var player: Player
    val game: Game

    private val background = Assets.image("background.png")
    private val screen = Rect(Vec2(0f, 0f), Vec2(Entity.WINDOW_WIDTH, Entity.WINDOW_HEIGHT))

    init {
        makeMap()
        buildLevel()
        game = Game(this, player)
        game.pauseGame("Zombie Knight", "Tap or press Enter to Begin", null)
    }

    private fun makeMap() {
        // The platforms: one row each, from one column to another.
        putPlatform(3, 0, 14)
        putPlatform(3, 25, 39)
        putPlatform(8, 11, 28)
        putPlatform(10, 0, 5)
        putPlatform(10, 34, 39)
        putPlatform(15, 0, 15)
        putPlatform(15, 24, 39)
        putPlatform(18, 18, 21)
        // The ground: GROUND all the way across, dirt under it.
        fillRow(21, GROUND)
        fillRow(22, DIRT)
        // One of each: the ruby maker, the player, and a portal in each corner.
        tileMap[3][19] = RUBY_MAKER
        tileMap[17][20] = PLAYER
        tileMap[2][0] = GREEN_PORTAL
        tileMap[2][38] = PURPLE_PORTAL
        tileMap[20][0] = PURPLE_PORTAL
        tileMap[20][38] = GREEN_PORTAL
    }

    private fun putPlatform(row: Int, first: Int, last: Int) {
        for (j in first..last) tileMap[row][j] = CENTER_PLATFORM
        if (first > 0) tileMap[row][first] = LEFT_PLATFORM
        if (last < COLS - 1) tileMap[row][last] = RIGHT_PLATFORM
    }

    private fun fillRow(row: Int, type: Type) {
        for (j in 0 until COLS) tileMap[row][j] = type
    }

    private fun buildLevel() {
        for (i in tileMap.indices) {
            for (j in tileMap[i].indices) {
                val pos = Vec2(j * Tile.SIZE.x, i * Tile.SIZE.y)   // column j across, row i down
                when (val type = tileMap[i][j]) {
                    EMPTY -> {}
                    DIRT, GROUND, LEFT_PLATFORM, CENTER_PLATFORM, RIGHT_PLATFORM -> addTile(pos, type)
                    RUBY_MAKER -> rubyMaker = RubyMaker
                    GREEN_PORTAL -> addPortal(pos, "green")
                    PURPLE_PORTAL -> addPortal(pos, "purple")
                    PLAYER -> player = Player(pos + Vec2(-32f, 32f), platforms, portals, input)
                }
            }
        }
    }

    private fun addTile(pos: Vec2, type: Type) {
        val t = Tile(pos, type)
        tiles.add(t)
        if (t.isPlatform) platforms.add(t)
    }

    private fun addPortal(pos: Vec2, color: String) {
        portals.add(Portal(pos, color))
    }

    fun spawnZombie(minSpeed: Int, maxSpeed: Int) {
        zombies.add(Zombie(platforms, portals, minSpeed, maxSpeed))
    }

    fun spawnRuby() {
        rubies.add(Ruby(platforms, portals))
    }

    private fun spawnBullet(b: Bullet) {
        bullets.add(b)
    }

    fun clearAll() {
        zombies.clear()
        bullets.clear()
        rubies.clear()
    }

    fun step() {
        if (game.paused) {
            if (input.justPressed(Action.ACCEPT)) game.resume()
            input.endTick()
            return
        }
        if (input.justPressed(Action.JUMP)) player.jump()
        if (input.justPressed(Action.FIRE)) spawnBullet(player.fire())

        rubyMaker.update()
        for (p in portals) p.update()
        player.update()
        for (b in bullets) b.update()
        for (z in zombies) z.update()
        for (r in rubies) r.update()
        game.update()

        // Drop anything whose `alive` went false this tick.
        bullets.removeAll { !it.alive }
        zombies.removeAll { !it.alive }
        rubies.removeAll { !it.alive }
        input.endTick()
    }

    fun draw(surface: Surface) {
        drawLevel(surface)
        drawActors(surface)
    }

    fun drawLevel(surface: Surface) {
        surface.drawImage(background, screen, false)
        for (t in tiles) t.draw(surface)
    }

    fun drawActors(surface: Surface) {
        rubyMaker.draw(surface)
        for (p in portals) p.draw(surface)
        player.draw(surface)
        for (b in bullets) b.draw(surface)
        for (z in zombies) z.draw(surface)
        for (r in rubies) r.draw(surface)
    }

    companion object {
        const val ROWS = 23
        const val COLS = 40
    }
}