package com.padawinz.raft

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GameTest {

    @Test
    fun coreLoop_craftPlaceTradeEat() {
        val g = Game()
        assertEquals(9, g.tiles.size)
        // build a plank tile
        g.inv[Item.WOOD.ordinal] = 20
        assertTrue(g.craft(Game.RECIPES[0]))
        assertFalse(g.place(1, 1))          // occupied raft tile is not valid for planks
        assertTrue(g.place(3, 1))
        assertEquals(10, g.tiles.size)
        assertEquals(18, g.inv[Item.WOOD.ordinal])
        // brazier, then cook
        g.inv[Item.SCRAP.ordinal] = 5
        g.craft(Game.RECIPES[2]); assertTrue(g.place(0, 0))
        g.inv[Item.FISH.ordinal] = 4
        g.craft(Game.RECIPES.first { it.name == "Cook fish" })
        assertEquals(1, g.inv[Item.COOKED.ordinal])
        // eat
        g.hunger = 10f; g.eat(Item.COOKED); assertEquals(40f, g.hunger, 0.01f)
        // night brings a spirit, trading works once
        g.skipToNight(); assertTrue(g.isNight); assertNotNull(g.spirit)
        g.inv[Item.FISH.ordinal] = 10; g.inv[Item.COOKED.ordinal] = 10; g.inv[Item.BERRY.ordinal] = 10
        assertTrue(g.trade()); assertFalse(g.trade())
        // plot: plant, grow, harvest
        g.spirit = null
        g.craft(Game.RECIPES[3]); assertTrue(g.place(2, 2))
        g.inv[Item.SEED.ordinal] = 1
        g.tapTile(2, 2); assertEquals(0f, g.tile(2, 2)!!.growth, 0f)
        g.t.godMode = true
        repeat(70 * 20) { g.update(0.05f) }
        g.tapTile(2, 2); assertTrue(g.inv[Item.BERRY.ordinal] >= 2)
        // save / load round trip
        val s = g.save(); val g2 = Game(); g2.load(s)
        assertEquals(g.tiles.size, g2.tiles.size); assertEquals(g.day, g2.day)
    }

    @Test
    fun starvingKills() {
        val g = Game()
        g.hunger = 0f; g.warmth = 0f; g.health = 5f
        repeat(100) { g.update(0.05f) }
        assertTrue(g.dead)
    }

    @Test
    fun screenshots() {
        val ctl = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val act = ctl.get()
        val view = act.window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as GameView
        val gameField = GameView::class.java.getDeclaredField("game").apply { isAccessible = true }
        val game = gameField.get(view) as Game
        val tabField = GameView::class.java.getDeclaredField("tab").apply { isAccessible = true }
        val w = 1080; val h = 2340
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val out = File("build/screens").apply { mkdirs() }
        fun shot(name: String) {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp)); view.draw(Canvas(bmp))
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        game.t.godMode = true
        game.inv[Item.WOOD.ordinal] = 30; game.inv[Item.SCRAP.ordinal] = 10; game.inv[Item.FISH.ordinal] = 6
        game.tiles[game.key(3, 1)] = Tile(); game.tiles[game.key(3, 2)] = Tile()
        game.tile(0, 0)!!.building = Building.HUT
        game.tile(2, 0)!!.building = Building.BRAZIER
        game.tile(2, 2)!!.building = Building.SAIL
        game.walkTo(1, 2); game.handCooldown = 1f
        game.tile(0, 2)!!.building = Building.PLOT; game.tile(0, 2)!!.growth = 0.7f
        repeat(30) { game.update(0.1f) }
        shot("1-day")
        game.skipToNight(); repeat(5) { game.update(0.1f) }
        shot("2-night")
        val tabs = GameView.Tab.entries
        for (t in listOf(GameView.Tab.CRAFT, GameView.Tab.SPIRITS, GameView.Tab.BAG, GameView.Tab.MAP, GameView.Tab.DEBUG)) {
            tabField.set(view, t); shot("3-" + t.name.lowercase())
        }
        tabField.set(view, tabs[0])
        game.craft(Game.RECIPES[0]); shot("4-placing")
        game.placing = null; game.health = 0f; game.dead = true; shot("5-gameover")
    }
}
