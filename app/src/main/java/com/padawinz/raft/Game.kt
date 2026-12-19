package com.padawinz.raft

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class Item(val label: String, val icon: String, val food: Float = 0f, val heat: Float = 0f) {
    WOOD("Wood", "wood"),
    SCRAP("Scrap", "scrap"),
    FISH("Raw fish", "fish", food = 12f),
    COOKED("Cooked fish", "cooked", food = 30f, heat = 4f),
    OIL("Fish oil", "oil"),
    SEED("Glow seed", "seed"),
    BERRY("Glow berry", "berry", food = 18f, heat = 6f),
}

enum class Building(val label: String) { LANTERN("Lantern"), BRAZIER("Brazier"), PLOT("Crop plot"), HUT("Hut"), SAIL("Sail") }

/** A raft tile. growth: -1 = empty plot, 0..1 growing, >= 1 ready to harvest. */
class Tile(var building: Building? = null, var growth: Float = -1f)

class Recipe(
    val name: String,
    val icon: String,
    val cost: List<Pair<Item, Int>>,
    val desc: String,
    val placesTile: Boolean = false,
    val building: Building? = null,
    val output: Pair<Item, Int>? = null,
    val needsBrazier: Boolean = false,
) {
    val placeable get() = placesTile || building != null
}

class Debris(var x: Float, val y: Float, val item: Item, val amount: Int, val bob: Float)

class SpiritType(val name: String, val quote: String, val give: List<Pair<Item, Int>>, val get: Pair<Item, Int>)

class Spirit(val type: Int, val gx: Int, val gy: Int)

/** Every gameplay number lives here so the debug menu can tweak it live. */
class Tunables {
    var timeScale = 1f          // multiplies the whole simulation speed
    var dayLength = 100f        // seconds for a full day + night cycle
    var hungerDrain = 0.35f     // per second
    var warmthDrain = 1.0f      // per second at night, before braziers and huts
    var warmthRegen = 0.8f      // per second in daytime
    var fuelDrain = 1.2f        // lantern fuel per second at night
    var starveDamage = 2f       // health per second when hunger or warmth is empty
    var healRate = 0.5f         // health per second when fed and warm
    var debrisRate = 1f         // multiplies how often debris floats by
    var fishChance = 0.45f      // chance the hand button catches a fish
    var growTime = 60f          // seconds for a glow seed to ripen
    var lightRadius = 2.2f      // lantern light radius in tiles at full fuel
    var walkSpeed = 2.5f        // character speed in tiles per second
    var darkCold = 0.6f         // extra warmth drain per second when standing outside the light at night
    var sailBoost = 0.5f        // each sail adds this much to debris rate and drift speed
    var godMode = false         // stats never drop
    var freeCraft = false       // crafting and building cost nothing
    var showGrid = false        // draw grid coordinates on tiles
}

class Game {
    val rnd = Random(System.nanoTime())
    val t = Tunables()

    val tiles = HashMap<Long, Tile>()
    val inv = IntArray(Item.entries.size)
    var hunger = 80f
    var health = 100f
    var warmth = 80f
    var fuel = 100f
    var clock = 40f          // seconds into the current day cycle
    var day = 1
    var dead = false
    var distance = 0f
    val debris = mutableListOf<Debris>()
    var spawnTimer = 1f
    var spirit: Spirit? = null
    var tradedTonight = false
    val hearts = IntArray(SPIRITS.size)
    var handCooldown = 0f
    var placing: Recipe? = null
    var message = ""
    // the survivor: position in grid coords and the tile they walk to
    var px = 1f
    var py = 1f
    var tx = 1
    var ty = 1
    val walking get() = abs(px - tx) > 0.01f || abs(py - ty) > 0.01f
    var messageTime = 0f
    private var warnTimer = 0f

    init { reset() }

    fun reset() {
        tiles.clear()
        for (x in 0..2) for (y in 0..2) tiles[key(x, y)] = Tile()
        tiles[key(1, 1)]!!.building = Building.LANTERN
        inv.fill(0)
        inv[Item.WOOD.ordinal] = 4
        inv[Item.SCRAP.ordinal] = 1
        inv[Item.FISH.ordinal] = 1
        inv[Item.OIL.ordinal] = 1
        hunger = 80f; health = 100f; warmth = 80f; fuel = 100f
        clock = 40f; day = 1; dead = false; distance = 0f
        debris.clear(); spirit = null; tradedTonight = false
        hearts.fill(0); placing = null
        px = 1f; py = 0f; tx = 1; ty = 0
        say("Tap the raft to walk, debris to hook it, the hand to fish")
    }

    // ---- time ----
    private val f get() = clock / t.dayLength           // 0..1 through the cycle
    val isNight get() = f >= 0.58f && f < 0.95f
    /** 0 in daytime, 1 at night, eased through dusk and dawn. */
    val darkness: Float
        get() = when {
            f < 0.55f -> 0f
            f < 0.62f -> (f - 0.55f) / 0.07f
            f < 0.93f -> 1f
            else -> 1f - (f - 0.93f) / 0.07f
        }

    fun timeLabel(): String {
        val secs = if (isNight) ((0.95f - f) * t.dayLength).toInt() else {
            val toDusk = if (f < 0.58f) 0.58f - f else 1.58f - f
            (toDusk * t.dayLength).toInt()
        }
        return if (isNight) "Night $day · ${secs}s to dawn" else "Day $day · ${secs}s to dusk"
    }

    // ---- helpers ----
    fun key(x: Int, y: Int): Long = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)
    fun kx(k: Long) = (k shr 32).toInt()
    fun ky(k: Long) = k.toInt()
    fun tile(x: Int, y: Int) = tiles[key(x, y)]
    fun count(b: Building) = tiles.values.count { it.building == b }
    fun has(item: Item, n: Int) = inv[item.ordinal] >= n
    fun add(item: Item, n: Int) { inv[item.ordinal] += n }

    fun say(s: String) { message = s; messageTime = 3.5f }

    fun bounds(): IntArray {
        var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = Int.MIN_VALUE; var maxY = Int.MIN_VALUE
        for (k in tiles.keys) {
            minX = min(minX, kx(k)); maxX = max(maxX, kx(k)); minY = min(minY, ky(k)); maxY = max(maxY, ky(k))
        }
        return intArrayOf(minX, minY, maxX, maxY)
    }

    /** Light sources in grid coords: x, y, radius in tiles. */
    fun lights(): List<FloatArray> {
        val out = ArrayList<FloatArray>()
        val ff = if (fuel > 0) 0.55f + 0.45f * fuel / 100f else 0.3f
        for ((k, tl) in tiles) {
            when (tl.building) {
                Building.LANTERN -> out.add(floatArrayOf(kx(k).toFloat(), ky(k).toFloat(), t.lightRadius * ff))
                Building.BRAZIER -> out.add(floatArrayOf(kx(k).toFloat(), ky(k).toFloat(), 1.2f))
                else -> {}
            }
        }
        return out
    }

    // ---- simulation ----
    fun update(rawDt: Float) {
        if (dead) return
        val dt = rawDt * t.timeScale
        if (messageTime > 0) messageTime -= rawDt
        if (handCooldown > 0) handCooldown -= dt

        val wasNight = isNight
        clock += dt
        if (clock >= t.dayLength) { clock -= t.dayLength; day++ }
        val sailMul = 1f + t.sailBoost * count(Building.SAIL)
        distance += dt * 0.02f * sailMul

        // walk toward the target tile
        val ddx = tx - px; val ddy = ty - py
        val len = hypot(ddx, ddy)
        if (len > 0.001f) {
            val step = min(len, t.walkSpeed * dt)
            px += ddx / len * step; py += ddy / len * step
        }
        if (!wasNight && isNight) onNightStart()
        if (wasNight && !isNight) onDawn()

        // meters
        if (!t.godMode) {
            hunger -= t.hungerDrain * dt
            if (isNight) {
                var drain = t.warmthDrain - 0.25f * count(Building.BRAZIER) - 0.35f * count(Building.HUT)
                drain = max(0.15f, drain)
                if (fuel <= 0) drain += 0.5f
                if (!playerLit()) drain += t.darkCold
                warmth -= drain * dt
                fuel -= t.fuelDrain * dt
            } else {
                warmth += t.warmthRegen * dt
            }
            if (hunger <= 0) health -= t.starveDamage * dt
            if (warmth <= 0) health -= t.starveDamage * dt
            if (hunger > 30 && warmth > 30) health += t.healRate * dt
        }
        hunger = hunger.coerceIn(0f, 100f)
        warmth = warmth.coerceIn(0f, 100f)
        fuel = fuel.coerceIn(0f, 100f)
        health = health.coerceIn(0f, 100f)
        if (health <= 0f) { dead = true; placing = null; return }

        warnTimer -= dt
        if (warnTimer <= 0) {
            when {
                isNight && !playerLit() && warmth < 60 -> { say("It's cold in the dark. Walk back into the light"); warnTimer = 12f }
                isNight && warmth < 25 -> { say("Getting cold, stay in the light"); warnTimer = 12f }
                hunger < 20 -> { say("You're starving. Eat something from your Bag."); warnTimer = 12f }
                isNight && fuel <= 0 -> { say("The lantern is out! Tap the lantern button to add fuel."); warnTimer = 12f }
            }
        }

        // crops
        for (tl in tiles.values) if (tl.building == Building.PLOT && tl.growth in 0f..0.9999f) {
            tl.growth = min(1f, tl.growth + dt / t.growTime)
        }

        // debris
        val b = bounds()
        spawnTimer -= dt * t.debrisRate * sailMul
        if (spawnTimer <= 0) {
            spawnTimer = 2.5f + rnd.nextFloat() * 2f
            val r = rnd.nextFloat()
            val (item, amt) = when {
                r < 0.5f -> Item.WOOD to 1
                r < 0.65f -> Item.WOOD to 3
                r < 0.9f -> Item.SCRAP to 1
                else -> Item.FISH to 1
            }
            val y = b[1] - 3 + rnd.nextFloat() * (b[3] - b[1] + 6)
            debris.add(Debris(b[0] - 6f, y, item, amt, rnd.nextFloat() * 6f))
        }
        val it = debris.iterator()
        while (it.hasNext()) {
            val d = it.next()
            d.x += 0.45f * dt * sailMul
            if (d.x > b[2] + 6) it.remove()
        }
    }

    private fun onNightStart() {
        tradedTonight = false
        spawnSpirit()
    }

    private fun onDawn() {
        spirit?.let { say("${SPIRITS[it.type].name} drifted away with the dawn") }
        spirit = null
    }

    fun spawnSpirit(type: Int = rnd.nextInt(SPIRITS.size)) {
        val free = tiles.filter { it.value.building == null }.keys.toList()
        val k = if (free.isNotEmpty()) free[rnd.nextInt(free.size)] else tiles.keys.first()
        spirit = Spirit(type, kx(k), ky(k))
        tradedTonight = false
        say("${SPIRITS[type].name} drifted in. Open Spirits to trade.")
    }

    // ---- actions ----
    fun collect(d: Debris) {
        debris.remove(d)
        add(d.item, d.amount)
        say("Hooked ${d.amount} ${d.item.label.lowercase()}")
    }

    fun fish() {
        if (handCooldown > 0 || dead) return
        handCooldown = 1.5f
        if (rnd.nextFloat() < t.fishChance) { add(Item.FISH, 1); say("Caught a fish!") }
        else say("Nothing bites…")
    }

    fun refuel() {
        if (fuel >= 99f) { say("The lantern is full"); return }
        when {
            has(Item.OIL, 1) -> { add(Item.OIL, -1); fuel = min(100f, fuel + 50f); say("Lantern fuelled with oil (+50)") }
            has(Item.WOOD, 1) -> { add(Item.WOOD, -1); fuel = min(100f, fuel + 20f); say("Lantern fuelled with wood (+20)") }
            else -> say("No oil or wood to burn")
        }
    }

    fun eat(item: Item) {
        if (!has(item, 1) || item.food <= 0) return
        add(item, -1)
        hunger = min(100f, hunger + item.food)
        warmth = min(100f, warmth + item.heat)
        say("Ate ${item.label.lowercase()}")
    }

    fun canAfford(r: Recipe) = t.freeCraft || r.cost.all { has(it.first, it.second) }
    fun brazierOk(r: Recipe) = !r.needsBrazier || count(Building.BRAZIER) > 0

    private fun pay(r: Recipe) { if (!t.freeCraft) for ((i, n) in r.cost) add(i, -n) }

    /** Returns true if crafting started placement mode. */
    fun craft(r: Recipe): Boolean {
        if (!canAfford(r) || !brazierOk(r)) return false
        if (r.placeable) {
            placing = r
            say("Tap a glowing spot to place the ${r.name}")
            return true
        }
        pay(r)
        r.output?.let { add(it.first, it.second); say("Crafted ${it.second} ${it.first.label.lowercase()}") }
        return false
    }

    fun validSpot(x: Int, y: Int): Boolean {
        val r = placing ?: return false
        return if (r.placesTile) {
            tile(x, y) == null && (tile(x + 1, y) != null || tile(x - 1, y) != null || tile(x, y + 1) != null || tile(x, y - 1) != null)
        } else {
            val tl = tile(x, y) ?: return false
            tl.building == null && !(spirit?.gx == x && spirit?.gy == y)
        }
    }

    fun place(x: Int, y: Int): Boolean {
        val r = placing ?: return false
        if (!validSpot(x, y) || !canAfford(r)) return false
        pay(r)
        if (r.placesTile) tiles[key(x, y)] = Tile()
        else tile(x, y)!!.building = r.building
        placing = null
        say("Placed ${r.name}")
        return true
    }

    fun playerLit() = lights().any { dist(px, py, it[0], it[1]) <= it[2] * 0.8f }

    fun walkTo(x: Int, y: Int) { if (tile(x, y) != null) { tx = x; ty = y } }

    fun tapTile(x: Int, y: Int) {
        val tl = tile(x, y) ?: return
        walkTo(x, y)
        when (tl.building) {
            Building.PLOT -> when {
                tl.growth < 0f -> if (has(Item.SEED, 1)) { add(Item.SEED, -1); tl.growth = 0f; say("Planted a glow seed") }
                                  else say("Trade with spirits for glow seeds")
                tl.growth >= 1f -> {
                    add(Item.BERRY, 2)
                    val seed = rnd.nextFloat() < 0.6f
                    if (seed) add(Item.SEED, 1)
                    tl.growth = -1f
                    say("Harvested 2 glow berries" + if (seed) " and a seed" else "")
                }
                else -> say("Growing… ${(tl.growth * 100).toInt()}%")
            }
            Building.LANTERN -> say("Lantern fuel ${fuel.toInt()}%")
            Building.BRAZIER -> say("A brazier: warms the night, lets you cook")
            Building.HUT -> say("A hut: keeps you warm at night")
            Building.SAIL -> say("A sail: the raft drifts faster, more debris floats by")
            null -> {}
        }
    }

    fun trade(): Boolean {
        val s = spirit ?: return false
        val type = SPIRITS[s.type]
        if (tradedTonight) return false
        if (!t.freeCraft && !type.give.all { has(it.first, it.second) }) return false
        if (!t.freeCraft) for ((i, n) in type.give) add(i, -n)
        add(type.get.first, type.get.second)
        hearts[s.type] = min(5, hearts[s.type] + 1)
        tradedTonight = true
        say("${type.name} gave you ${type.get.second} ${type.get.first.label.lowercase()}")
        return true
    }

    // ---- debug ----
    fun skipToNight() { val wasNight = isNight; clock = t.dayLength * 0.6f; if (!wasNight) onNightStart() }
    fun skipToDay() { val wasNight = isNight; clock = 0f; day++; if (wasNight) onDawn() }

    // ---- save / load ----
    fun save(): String {
        val o = JSONObject()
        o.put("hunger", hunger.toDouble()); o.put("health", health.toDouble())
        o.put("warmth", warmth.toDouble()); o.put("fuel", fuel.toDouble())
        o.put("clock", clock.toDouble()); o.put("day", day); o.put("distance", distance.toDouble())
        o.put("inv", JSONArray(inv.toList()))
        o.put("hearts", JSONArray(hearts.toList()))
        o.put("tx", tx); o.put("ty", ty)
        val ta = JSONArray()
        for ((k, tl) in tiles) ta.put(JSONArray(listOf(kx(k), ky(k), tl.building?.ordinal ?: -1, tl.growth.toDouble())))
        o.put("tiles", ta)
        return o.toString()
    }

    fun load(s: String) {
        try {
            val o = JSONObject(s)
            hunger = o.getDouble("hunger").toFloat(); health = o.getDouble("health").toFloat()
            warmth = o.getDouble("warmth").toFloat(); fuel = o.getDouble("fuel").toFloat()
            clock = o.getDouble("clock").toFloat(); day = o.getInt("day"); distance = o.getDouble("distance").toFloat()
            val ia = o.getJSONArray("inv"); for (i in 0 until min(ia.length(), inv.size)) inv[i] = ia.getInt(i)
            val ha = o.getJSONArray("hearts"); for (i in 0 until min(ha.length(), hearts.size)) hearts[i] = ha.getInt(i)
            val ta = o.getJSONArray("tiles")
            tiles.clear()
            for (i in 0 until ta.length()) {
                val a = ta.getJSONArray(i)
                val b = a.getInt(2)
                tiles[key(a.getInt(0), a.getInt(1))] = Tile(if (b >= 0) Building.entries[b] else null, a.getDouble(3).toFloat())
            }
            if (tiles.isEmpty()) reset()
            tx = o.optInt("tx", 1); ty = o.optInt("ty", 0)
            if (tile(tx, ty) == null) { val k = tiles.keys.first(); tx = kx(k); ty = ky(k) }
            px = tx.toFloat(); py = ty.toFloat()
            dead = health <= 0f
        } catch (e: Exception) {
            reset()
        }
    }

    companion object {
        val RECIPES = listOf(
            Recipe("Plank tile", "plank", listOf(Item.WOOD to 2), "Grow the raft by one tile.", placesTile = true),
            Recipe("Lantern", "lantern", listOf(Item.WOOD to 3, Item.SCRAP to 1, Item.OIL to 1), "More light: colour reaches further.", building = Building.LANTERN),
            Recipe("Brazier", "brazier", listOf(Item.WOOD to 4, Item.SCRAP to 2), "Warms the night. Lets you cook fish.", building = Building.BRAZIER),
            Recipe("Crop plot", "plot", listOf(Item.WOOD to 3), "Plant glow seeds from the spirits.", building = Building.PLOT),
            Recipe("Hut", "hut", listOf(Item.WOOD to 8, Item.SCRAP to 3), "Shelter. Much less cold at night.", building = Building.HUT),
            Recipe("Sail", "sail", listOf(Item.WOOD to 6, Item.SCRAP to 2), "Catch the wind: drift faster, more debris.", building = Building.SAIL),
            Recipe("Fish oil", "oil", listOf(Item.FISH to 2), "Press fish into lantern oil.", output = Item.OIL to 1),
            Recipe("Cook fish", "cooked", listOf(Item.FISH to 1, Item.WOOD to 1), "Cooked fish fills you up more.", output = Item.COOKED to 1, needsBrazier = true),
        )

        val SPIRITS = listOf(
            SpiritType("Mossy", "Three silver fish, and I'll give you a seed that glows in the dark. It grows even at night.",
                listOf(Item.FISH to 3), Item.SEED to 1),
            SpiritType("The Drowned Keeper", "Wood and a scrap of iron… and I'll press you oil from the deep.",
                listOf(Item.WOOD to 3, Item.SCRAP to 1), Item.OIL to 2),
            SpiritType("Lumen", "Glow berries! Two of them, and my scrap is yours.",
                listOf(Item.BERRY to 2), Item.SCRAP to 4),
            SpiritType("Old Tide", "Something warm to eat, little raft. Two cooked fish for a pile of planks.",
                listOf(Item.COOKED to 2), Item.WOOD to 5),
        )

        fun dist(ax: Float, ay: Float, bx: Float, by: Float) = hypot(ax - bx, ay - by)
    }
}
