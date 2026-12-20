package com.arena.wasteland

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val START = "start"
private const val CREATE = "character-creation"
private const val SURVIVAL = "survival-settings"
private const val TRAIT = "trait"
private const val REVIEW = "review"
private const val BEGINNING = "beginning"
private const val OUT_OF_TOWER = "out-of-tower"
private const val INTO_WASTE = "into-the-waste"
private const val KEEP_WALKING = "keep-on-walking"
private const val ENCOUNTER = "encounter"
private const val WAIT = "encounter-wait"
private const val HIDE = "encounter-hide"
private const val DEFEAT = "encounter-defeat"
private const val STAY_HIDDEN = "stay-hidden"
private const val HIDE_END = "hide-end"
private const val RUN = "run-away"
private const val RUN_END = "run-end"
private const val NOGAS_ROAD = "nogas-road"
private const val NOGAS_DAWN = "nogas-dawn"
private const val NOGAS_ARRIVAL = "nogas-arrival"
private const val FRANK_INTRO = "frank-intro"
private const val FRANK_REAL = "frank-real-name"
private const val FRANK_UNKNOWN = "frank-unknown-name"
private const val FRANK_FAKE = "frank-fake-name"
private const val NOGAS_BAR = "nogas-bar"
private const val NOGAS_TOWN = "nogas-town"
private const val BAR_MENU = "bar-menu"
private const val JOHNNY_SHOP = "johnny-shop"
private const val JOHNNY_BUY = "johnny-buy"
private enum class ShopItem(val label: String, val key: String, val quantity: Int, val price: Int) {
    PIPE_GUN("Pipe Gun", "inventory.pipeGun", 1, 10),
    SHELL("12-gauge shell", "inventory.shells12Gauge", 1, 7),
    SHELLS_10("12-gauge shells ×10", "inventory.shells12Gauge", 10, 70),
    SHELLS_50("12-gauge shells ×50", "inventory.shells12Gauge", 50, 350),
    TUNA("Canned Tuna", "inventory.cannedTuna", 1, 15),
    SOUP("Canned Tomato Soup", "inventory.cannedTomatoSoup", 1, 12)
}
private const val FRANK_TALK = "frank-talk"
private const val FRANK_CPU = "frank-cpu"
private const val FRANK_PARENTS = "frank-parents"
private enum class JournalTab { QUESTS, INVENTORY }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val save = getSharedPreferences("prototype", MODE_PRIVATE)
        val checkpoint = Checkpoint(getSharedPreferences("checkpoint", MODE_PRIVATE))
        val initial = save.getString("passage", START)?.takeIf { it in setOf(START, CREATE, SURVIVAL, TRAIT, REVIEW, BEGINNING, OUT_OF_TOWER, INTO_WASTE, KEEP_WALKING, ENCOUNTER, WAIT, HIDE, DEFEAT, STAY_HIDDEN, HIDE_END, RUN, RUN_END, NOGAS_ROAD, NOGAS_DAWN, NOGAS_ARRIVAL, FRANK_INTRO, FRANK_REAL, FRANK_UNKNOWN, FRANK_FAKE, NOGAS_BAR, NOGAS_TOWN, BAR_MENU, FRANK_TALK, FRANK_CPU, FRANK_PARENTS, JOHNNY_SHOP, JOHNNY_BUY) } ?: START
        if (initial == START) save.edit().putInt("hunger", 20).putInt("thirst", 20).apply()
        setContent {
            var current by remember { mutableStateOf(initial) }
            var draft by remember {
                mutableStateOf(CharacterDraft(
                    name = save.getString("name", "").orEmpty(),
                    surname = save.getString("surname", "").orEmpty(),
                    appearance = AppearanceField.entries.associateWith {
                        save.getString("appearance.${it.name}", "").orEmpty()
                    },
                    scores = Attribute.entries.associateWith { save.getInt("score.${it.name}", 5) }
                ))
            }
            var trait by remember {
                mutableStateOf(Trait.entries.firstOrNull { it.name == save.getString("trait", null) } ?: Trait.NONE)
            }
            var survivalDisabled by remember { mutableStateOf(save.getBoolean("survival.disabled", false)) }
            var journalTab by rememberSaveable { mutableStateOf<JournalTab?>(null) }
            var canteenWater by remember { mutableStateOf(save.getString("canteen.water", "empty").orEmpty()) }
            var health by remember { mutableStateOf(save.getInt("health", 100)) }
            var pipeGunEquipped by remember { mutableStateOf(save.getBoolean("inventory.pipeGunEquipped", false)) }
            var encounterHint by rememberSaveable { mutableStateOf(false) }
            var gunpowder by remember { mutableStateOf(save.getInt("gunpowder", 0)) }
            var clockMinutes by remember { mutableStateOf(save.getInt("hour", 8) * 60 + save.getInt("minute", 53)) }
            var shopMessage by rememberSaveable { mutableStateOf<String?>(null) }
            var orderMessage by rememberSaveable { mutableStateOf(save.getString("bar.receipt", null)) }
            var foodStock by remember { mutableStateOf(CannedFood.entries.associateWith { save.getInt(it.key, 0) }) }
            var hunger by remember { mutableStateOf(save.getInt("hunger", 20)) }
            var thirst by remember { mutableStateOf(save.getInt("thirst", 20)) }
            var foodMessage by remember { mutableStateOf<String?>(null) }
            fun eat(food: CannedFood) {
                val result = eatCannedFood(food, save.getInt(food.key, 0), health,
                    save.getInt("maxHealth", 100), hunger, food.healing.random()) ?: return
                save.edit().putInt(food.key, result.stock).putInt("health", result.health)
                    .putInt("hunger", result.hunger).putInt("meals", save.getInt("meals", 0) + 1).apply()
                foodMessage = "${food.label}: +${result.health - health} health, −15 hunger."
                health = result.health
                hunger = result.hunger
                foodStock = foodStock + (food to result.stock)
            }
            var drinkMessage by remember { mutableStateOf<String?>(null) }
            fun drink() {
                if (save.getInt("inventory.canteen", 0) <= 0) return
                val result = drinkFromCanteen(canteenWater, health, save.getInt("maxHealth", 100),
                    save.getInt("thirst", 20), (20..30).random()) ?: return
                save.edit().putString("canteen.water", result.water).putInt("health", result.health)
                    .putInt("thirst", result.thirst).putInt("drinks", save.getInt("drinks", 0) + 1).apply()
                val restored = result.health - health
                canteenWater = result.water
                health = result.health
                thirst = result.thirst
                drinkMessage = "Health restored: +$restored. Canteen: ${result.water}."
            }
            var showRestart by rememberSaveable { mutableStateOf(false) }
            var saveError by remember { mutableStateOf(false) }
            var showSurvivalInfo by remember { mutableStateOf(false) }
            var showDisabledDialog by remember { mutableStateOf(false) }
            fun updateDraft(next: CharacterDraft) {
                draft = next
                val editor = save.edit().putString("name", next.name).putString("surname", next.surname)
                next.appearance.forEach { (field, value) -> editor.putString("appearance.${field.name}", value) }
                next.scores.forEach { (attribute, value) -> editor.putInt("score.${attribute.name}", value) }
                editor.apply()
            }
            fun currentMinute(): Int = (save.getInt("day", 1) - 1) * 1440 +
                save.getInt("hour", 8) * 60 + save.getInt("minute", 53)
            fun setStoryClock(editor: android.content.SharedPreferences.Editor, to: Int,
                nextHunger: Int = hunger, nextThirst: Int = thirst, nextHealth: Int = health) {
                editor.putInt("day", to / 1440 + 1).putInt("hour", (to % 1440) / 60).putInt("minute", to % 60)
                if (!survivalDisabled) {
                    val tick = survivalTick(currentMinute(), to,
                        save.getInt("survival.alarm", -1).takeIf { it >= 0 }, nextHunger, nextThirst)
                    editor.putInt("hunger", tick.hunger).putInt("thirst", tick.thirst)
                        .putInt("health", if (tick.fatal) 0 else nextHealth)
                    if (tick.nextAlarm == null) editor.remove("survival.alarm")
                    else editor.putInt("survival.alarm", tick.nextAlarm)
                }
            }
            fun advancePrologueClock(editor: android.content.SharedPreferences.Editor, minutes: Int,
                nextHunger: Int = hunger, nextHealth: Int = health) {
                setStoryClock(editor, currentMinute() + minutes, nextHunger = nextHunger, nextHealth = nextHealth)
            }
            fun effective(attribute: Attribute): Int = trait.apply(draft).scores.getValue(attribute) +
                if (survivalDisabled) 0 else survivalModifier(attribute, hunger, thirst)
            fun placeOrder(water: Boolean) {
                if (orderMessage != null) return
                val cost = if (water) 3 else 5
                if (gunpowder < cost) {
                    orderMessage = "Not enough gunpowder."
                    return
                }
                val nextHealth = (health + if (water) (20..30).random() else 40)
                    .coerceIn(0, save.getInt("maxHealth", 100))
                val editor = save.edit().putInt("gunpowder", gunpowder - cost).putInt("health", nextHealth)
                if (water) {
                    editor.putString("canteen.water", "full").putInt("thirst", save.getInt("thirst", 20) - 30)
                        .putInt("drinks", save.getInt("drinks", 0) + 1)
                } else {
                    editor.putInt("hunger", save.getInt("hunger", 20) - 20)
                        .putInt("meals", save.getInt("meals", 0) + 1)
                    advancePrologueClock(editor, 15, nextHunger = hunger - 20, nextHealth = nextHealth)
                }
                val receipt = if (water) "Canteen refilled. Thirst reduced by 30. Health restored: ${nextHealth - health}."
                    else "Meal served. Hunger reduced by 20. Health restored: ${nextHealth - health}."
                editor.putString("bar.receipt", receipt).apply()
                orderMessage = receipt
                gunpowder -= cost
                health = save.getInt("health", nextHealth)
                hunger = save.getInt("hunger", 20)
                thirst = save.getInt("thirst", 20)
                if (water) canteenWater = "full"
            }
            fun buy(item: ShopItem) {
                if (gunpowder < item.price) {
                    shopMessage = "Not enough gunpowder."
                    return
                }
                val stock = save.getInt(item.key, 0) + item.quantity
                val balance = gunpowder - item.price
                save.edit().putInt(item.key, stock).putInt("gunpowder", balance).apply()
                gunpowder = balance
                foodStock = CannedFood.entries.associateWith { save.getInt(it.key, 0) }
                shopMessage = "Purchased ${item.label}."
            }
            fun waitAtBar() {
                val editor = save.edit()
                advancePrologueClock(editor, 60)
                editor.apply()
                clockMinutes = save.getInt("hour", 8) * 60 + save.getInt("minute", 53)
                health = save.getInt("health", 100)
                hunger = save.getInt("hunger", 20)
                thirst = save.getInt("thirst", 20)
            }
            fun navigate(destination: String) {
                val origin = current
                if (origin == destination) return
                val editor = save.edit().putString("passage", destination)
                if (destination == START) editor.putInt("hunger", 20).putInt("thirst", 20)
                if (destination == BEGINNING) {
                    val result = trait.apply(draft)
                    editor.putInt("day", 1).putInt("hour", 8).putInt("minute", 53)
                        .putInt("second", 0).putInt("health", result.health).putInt("maxHealth", result.health)
                        .putInt("gunpowder", result.gunpowder).putInt("maxCompanions", result.maxCompanions)
                        .putString("armour", "Clean Clothes").putString("footwear", "Shoes")
                    result.scores.forEach { (attribute, score) -> editor.putInt("player.${attribute.name}", score) }
                    listOf("fucks", "anals", "orals", "getorals", "footjobs", "getfootjobs", "masturbate").forEach {
                        editor.putInt("experience.$it", result.experienceCounters[it] ?: 0)
                    }
                }
                when (destination) {
                    NOGAS_DAWN -> setStoryClock(editor, (save.getInt("day", 1) - 1) * 1440 + 370)
                    FRANK_INTRO -> advancePrologueClock(editor, 10)
                    FRANK_REAL -> editor.putBoolean("story.toldFrankName", true)
                    FRANK_CPU, FRANK_PARENTS -> advancePrologueClock(editor, 5)
                    BAR_MENU -> {
                        orderMessage = null
                        editor.remove("bar.receipt")
                    }
                    WAIT -> advancePrologueClock(editor, 5)
                    STAY_HIDDEN -> {
                        advancePrologueClock(editor, 10)
                        editor.putBoolean("story.cynthiaDied", true)
                    }
                    HIDE_END -> editor.putString("prologue.outcome", "hide")
                    RUN -> editor.putInt("health", (health - 50).coerceAtLeast(0))
                    RUN_END -> editor.putString("prologue.outcome", "run")
                    NOGAS_ROAD -> setStoryClock(editor, save.getInt("day", 1) * 1440 + 110)
                    DEFEAT -> editor.putInt("health.beforeEncounterDefeat", health).putInt("health", 0)
                    ENCOUNTER -> if (origin == DEFEAT) {
                        editor.putInt("health", save.getInt("health.beforeEncounterDefeat", 100))
                            .remove("health.beforeEncounterDefeat")
                    }
                    OUT_OF_TOWER -> editor.putInt("quest.findParents", 1).putInt("quest.towerCpu", 1)
                    INTO_WASTE -> {
                        editor.putInt("inventory.pipeGun", 1).putInt("inventory.shells12Gauge", 3)
                            .putInt("inventory.canteen", 1).putString("canteen.water", "half full")
                        advancePrologueClock(editor, 90)
                    }
                    KEEP_WALKING -> if (origin == INTO_WASTE) {
                        val health = save.getInt("health", 100)
                        editor.putInt("health", (health - 20).coerceIn(0, save.getInt("maxHealth", 100)))
                        advancePrologueClock(editor, 500, nextHealth = (health - 20).coerceIn(0, save.getInt("maxHealth", 100)))
                    }
                }
                editor.apply()
                if (destination in setOf(BEGINNING, ENCOUNTER, HIDE_END, RUN_END) &&
                    origin != DEFEAT && save.getInt("health", 100) > 0) {
                    saveError = !checkpoint.capture(save)
                }
                health = save.getInt("health", 100)
                gunpowder = save.getInt("gunpowder", 0)
                canteenWater = save.getString("canteen.water", "empty").orEmpty()
                drinkMessage = null
                foodMessage = null
                hunger = save.getInt("hunger", 20)
                thirst = save.getInt("thirst", 20)
                clockMinutes = save.getInt("hour", 8) * 60 + save.getInt("minute", 53)
                shopMessage = null
                current = destination
            }
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text("Work in progress", style = MaterialTheme.typography.labelLarge)
                        val survivalDefeat = !survivalDisabled && health == 0 && (hunger >= 100 || thirst >= 100)
                        TextButton(onClick = { showRestart = true }) { Text("Restart game") }
                        if (showRestart) {
                            AlertDialog(onDismissRequest = { showRestart = false },
                                title = { Text("Restart game?") },
                                text = { Text("This erases your character, current progress, and checkpoint.") },
                                confirmButton = {
                                    TextButton(onClick = {
                                        val cleared = save.edit().clear().commit()
                                        val checkpointCleared = getSharedPreferences("checkpoint", MODE_PRIVATE).edit().clear().commit()
                                        if (cleared && checkpointCleared) recreate() else saveError = true
                                        showRestart = false
                                    }) { Text("Restart") }
                                },
                                dismissButton = { TextButton(onClick = { showRestart = false }) { Text("Cancel") } })
                        }
                        if (saveError) Text("Could not update the local save.")
                        if (!survivalDefeat && current in setOf(BEGINNING, OUT_OF_TOWER, INTO_WASTE, KEEP_WALKING, ENCOUNTER, WAIT, HIDE, DEFEAT, STAY_HIDDEN, HIDE_END, RUN, RUN_END, NOGAS_ROAD, NOGAS_DAWN, NOGAS_ARRIVAL, FRANK_INTRO, FRANK_REAL, FRANK_UNKNOWN, FRANK_FAKE, NOGAS_BAR, NOGAS_TOWN, BAR_MENU, FRANK_TALK, FRANK_CPU, FRANK_PARENTS, JOHNNY_SHOP, JOHNNY_BUY)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { journalTab = JournalTab.QUESTS }) { Text("Quests") }
                                TextButton(onClick = { journalTab = JournalTab.INVENTORY }) { Text("Inventory") }
                            }
                            Text("Health: $health / ${save.getInt("maxHealth", 100)}")
                            if (!survivalDisabled) Text("Hunger: ${hunger.coerceAtLeast(0)} · Thirst: ${thirst.coerceAtLeast(0)}")
                            val tab = journalTab
                            if (tab != null) {
                                AlertDialog(
                                    onDismissRequest = { journalTab = null },
                                    title = { Text(if (tab == JournalTab.QUESTS) "Quests" else "Inventory") },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (tab == JournalTab.QUESTS) {
                                                val findParents = save.getInt("quest.findParents", 0) == 1
                                                val findCpu = save.getInt("quest.towerCpu", 0) == 1
                                                if (findParents) Text("Find your parents")
                                                if (findCpu) Text("Find a new CPU for the tower city")
                                                if (!findParents && !findCpu) Text("No active quests yet.")
                                            } else {
                                                Text("Clothing: ${save.getString("armour", "None")}")
                                                Text("Footwear: ${save.getString("footwear", "None")}")
                                                Text("Gunpowder: ${save.getInt("gunpowder", 0)} g")
                                                val pipeGun = save.getInt("inventory.pipeGun", 0)
                                                val shells = save.getInt("inventory.shells12Gauge", 0)
                                                CannedFood.entries.forEach { food ->
                                                    val stock = foodStock.getValue(food)
                                                    if (stock > 0) {
                                                        Text("${food.label} ×$stock")
                                                        TextButton(onClick = { eat(food) }) { Text("Eat ${food.label}") }
                                                    }
                                                }
                                                foodMessage?.let { Text(it) }
                                                val canteens = save.getInt("inventory.canteen", 0)
                                                if (pipeGun > 0) {
                                                    Text("Pipe gun ×$pipeGun${if (pipeGunEquipped) " (equipped)" else ""}")
                                                    TextButton(onClick = {
                                                        pipeGunEquipped = !pipeGunEquipped
                                                        save.edit().putBoolean("inventory.pipeGunEquipped", pipeGunEquipped).apply()
                                                    }) { Text(if (pipeGunEquipped) "Unequip pipe gun" else "Equip pipe gun") }
                                                }
                                                if (shells > 0) Text("12-gauge shells ×$shells")
                                                if (canteens > 0) {
                                                    Text("Canteen ×$canteens ($canteenWater)")
                                                    TextButton(onClick = { drink() }, enabled = canteenWater != "empty") {
                                                        Text("Drink from canteen")
                                                    }
                                                    drinkMessage?.let { Text(it) }
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = { TextButton(onClick = { journalTab = null }) { Text("Close") } }
                                )
                            }
                        }
                        if (survivalDefeat) {
                            Text("You died", style = MaterialTheme.typography.headlineMedium)
                            Text(if (thirst >= 100) "You succumbed to thirst." else "You succumbed to hunger.")
                            if (checkpoint.exists) Button(onClick = {
                                if (checkpoint.restore(save)) recreate() else saveError = true
                            }) { Text("Load last checkpoint") }
                        } else if (current == START) {
                            Text("Wasteland Lewdness", style = MaterialTheme.typography.headlineMedium)
                            Button(onClick = { navigate(CREATE) }) { Text("Begin your adventure") }
                            PackPreview()
                        } else if (current == CREATE) {
                            Text("Character creation", style = MaterialTheme.typography.headlineMedium)
                            OutlinedTextField(draft.name, { updateDraft(draft.copy(name = it)) },
                                label = { Text("Name") }, singleLine = true)
                            OutlinedTextField(draft.surname, { updateDraft(draft.copy(surname = it)) },
                                label = { Text("Surname") }, singleLine = true)
                            Text("Points remaining: ${draft.remaining}")
                            Attribute.entries.forEach { attribute ->
                                val score = draft.scores.getValue(attribute)
                                Text("${attribute.label}: $score")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { updateDraft(draft.adjust(attribute, -1)) },
                                        enabled = score > 0) { Text("Decrease") }
                                    Button(onClick = { updateDraft(draft.adjust(attribute, 1)) },
                                        enabled = score < 10 && draft.remaining > 0) { Text("Increase") }
                                }
                            }
                            Button(onClick = { updateDraft(draft.resetPoints()) }) { Text("Reset points") }
                            Text("Appearance", style = MaterialTheme.typography.titleLarge)
                            Text("These fields are optional.")
                            AppearanceField.entries.forEach { field ->
                                OutlinedTextField(
                                    value = draft.appearance[field].orEmpty(),
                                    onValueChange = { updateDraft(draft.copy(appearance = draft.appearance + (field to it))) },
                                    label = { Text(field.label) },
                                    singleLine = true
                                )
                            }
                            Button(onClick = { navigate(SURVIVAL) }) { Text("Next") }
                            TextButton(onClick = { navigate(START) }) { Text("Return to start") }
                        } else if (current == SURVIVAL) {
                            Text("Hunger and thirst system", style = MaterialTheme.typography.headlineMedium)
                            Text("You can disable hunger and thirst for a more casual experience.")
                            if (!showSurvivalInfo) {
                                TextButton(onClick = { showSurvivalInfo = true }) { Text("How it works") }
                            } else {
                                Text("Either meter reaching 100 is fatal. Below 20, hunger grants a point to Dexterity, Constitution and Strength, while thirst grants a point to Keen Sense, Charisma and Intelligence. Above 80, the corresponding attributes lose a point.")
                            }
                            if (survivalDisabled) {
                                Text("Hunger and thirst disabled.")
                            } else {
                                Button(onClick = {
                                    survivalDisabled = true
                                    save.edit().putBoolean("survival.disabled", true).apply()
                                    showDisabledDialog = true
                                }) { Text("Disable hunger and thirst") }
                            }
                            if (showDisabledDialog) {
                                AlertDialog(onDismissRequest = { showDisabledDialog = false },
                                    text = { Text("Hunger and thirst disabled.") },
                                    confirmButton = { TextButton(onClick = { showDisabledDialog = false }) { Text("OK") } })
                            }
                            Button(onClick = { navigate(TRAIT) }) { Text("Continue") }
                            TextButton(onClick = { navigate(CREATE) }) { Text("Return to character creation") }
                        } else if (current == TRAIT) {
                            Text("Traits", style = MaterialTheme.typography.headlineMedium)
                            Text("Choose one trait. Talented adds one point to the chosen attribute.")
                            Trait.entries.forEach { option ->
                                Button(onClick = {
                                    trait = option
                                    save.edit().putString("trait", option.name).apply()
                                    navigate(REVIEW)
                                }) { Text(option.label) }
                            }
                            TextButton(onClick = { navigate(SURVIVAL) }) { Text("Return to survival settings") }
                        } else if (current == REVIEW) {
                            val stats = trait.apply(draft)
                            Text("Character summary", style = MaterialTheme.typography.headlineMedium)
                            Text(listOf(draft.name, draft.surname).filter { it.isNotBlank() }.joinToString(" "))
                            Text(trait.label)
                            stats.scores.forEach { (attribute, score) -> Text("${attribute.label}: $score") }
                            Text("Health: ${stats.health} · Gunpowder: ${stats.gunpowder} g")
                            Text("Companion limit: ${stats.maxCompanions}")
                            Button(onClick = { navigate(BEGINNING) }) { Text("Finish") }
                            TextButton(onClick = { navigate(TRAIT) }) { Text("Change trait") }
                        } else if (current == BEGINNING) {
                            Text("Tower City", style = MaterialTheme.typography.headlineMedium)
                            Text("Day 1 · 08:53")
                            Text("You are a citizen of the tower city, or at least, you were.")
                            Button(onClick = { navigate(OUT_OF_TOWER) }) { Text("Continue") }
                        } else if (current == OUT_OF_TOWER) {
                            Text("Out of Tower City", style = MaterialTheme.typography.headlineMedium)
                            Text("Your parents went scavenging and never returned. The Tower revokes your citizenship and sends you to find a replacement CPU for the terminal that runs its elevators.")
                            Text("Quests: Find your parents · Find a new CPU for the tower city")
                            Button(onClick = { navigate(INTO_WASTE) }) { Text("Into the waste") }
                        } else if (current == INTO_WASTE) {
                            Text("Into the waste", style = MaterialTheme.typography.headlineMedium)
                            Text("The guards send you out with a pipe gun, three 12-gauge shells, and a half-full canteen.")
                            if (trait == Trait.MONEY) Text("You still have your emergency 100 g of gunpowder.")
                            if (effective(Attribute.INTELLIGENCE) <= 3) {
                                Text("Intelligence check failed: You hope the Tower returns your family's possessions.")
                            } else {
                                Text("Intelligence check passed: You do not believe the Tower will return your possessions.")
                            }
                            Button(onClick = { navigate(KEEP_WALKING) }) { Text("Keep on walking") }
                        } else if (current == KEEP_WALKING) {
                            Text("Keep on walking", style = MaterialTheme.typography.headlineMedium)
                            Text("The wind and heat took 20 health. Current health: $health.")
                            Text("Near sunset, three silhouettes appear on the horizon.")
                            Button(onClick = { navigate(ENCOUNTER) }) { Text("Continue") }
                        } else if (current == ENCOUNTER) {
                            val keenSense = effective(Attribute.KEEN_SENSE)
                            Text("Figures on the road", style = MaterialTheme.typography.headlineMedium)
                            Text(if (keenSense >= 6) "Keen Sense check passed: you make out three figures in improvised armour."
                                else "Keen Sense check failed: the figures are too far away to make out details.")
                            TextButton(onClick = { encounterHint = !encounterHint }) { Text("Hint") }
                            if (encounterHint) Text("The pipe gun is ineffective at this distance.")
                            Button(onClick = { navigate(WAIT) }) { Text("Ready yourself and wait") }
                            Button(onClick = { navigate(HIDE) }) { Text("Find a way to hide") }
                            Button(onClick = { navigate(DEFEAT) }, enabled = pipeGunEquipped) { Text("Fire your gun") }
                        } else if (current == DEFEAT) {
                            Text("You died", style = MaterialTheme.typography.headlineMedium)
                            Text("Your shot falls short and the group returns fire.")
                            Button(onClick = { navigate(ENCOUNTER) }) { Text("Retry encounter") }
                        } else if (current == STAY_HIDDEN) {
                            Text("Stay hidden", style = MaterialTheme.typography.headlineMedium)
                            Text("You stay silent. The group turns on itself and the survivor leaves without seeing you.")
                            Button(onClick = { navigate(HIDE_END) }) { Text("Continue") }
                        } else if (current == HIDE_END || current == RUN_END) {
                            Text("Back on the road", style = MaterialTheme.typography.headlineMedium)
                            Text(if (current == HIDE_END) "You leave your hiding place and continue your mission."
                                else "You escape and keep walking despite your injured leg.")
                            Button(onClick = { navigate(NOGAS_ROAD) }) { Text("Move on") }
                        } else if (current == NOGAS_ROAD) {
                            Text("Road to Nogas", style = MaterialTheme.typography.headlineMedium)
                            Text("A pileup blocks the highway bridge. You leave the road and make your way through the wasteland at night.")
                            Text("Day ${save.getInt("day", 2)} · 01:50")
                            Button(onClick = { navigate(NOGAS_DAWN) }) { Text("Continue") }
                        } else if (current == NOGAS_DAWN) {
                            Text("Dawn in the wasteland", style = MaterialTheme.typography.headlineMedium)
                            Text("Day ${save.getInt("day", 2)} · 06:10")
                            Text("At sunrise you spot buildings in the distance. You might find water, food, or a lead on your quests.")
                            Button(onClick = { navigate(NOGAS_ARRIVAL) }) { Text("Approach the settlement") }
                        } else if (current == NOGAS_ARRIVAL) {
                            Text("Nogas", style = MaterialTheme.typography.headlineMedium)
                            Text("A pre-war gas station is surrounded by wooden shacks and farmland.")
                            Text(if (effective(Attribute.KEEN_SENSE) >= 5)
                                "Keen Sense check passed: through the window you see people drinking at tables."
                            else "Keen Sense check failed: you can hear people inside but can't make out what they're doing.")
                            Button(onClick = { navigate(FRANK_INTRO) }) { Text("Enter the bar") }
                        } else if (current == FRANK_INTRO) {
                            Text("Meet Frank", style = MaterialTheme.typography.headlineMedium)
                            Text("Franklin, the bartender, introduces himself and asks for your name.")
                            Button(onClick = { navigate(FRANK_REAL) }) { Text("Tell him your name") }
                            Button(onClick = { navigate(FRANK_UNKNOWN) }) { Text("Don't tell him") }
                            Button(onClick = { navigate(FRANK_FAKE) }) { Text("Give him a fake name") }
                        } else if (current in setOf(FRANK_REAL, FRANK_UNKNOWN, FRANK_FAKE)) {
                            Text("Frank", style = MaterialTheme.typography.headlineMedium)
                            Text(when (current) {
                                FRANK_REAL -> "Frank says he'll remember your name."
                                FRANK_UNKNOWN -> "Frank lowers his hand without pressing you for a name."
                                else -> "Frank sounds doubtful, but accepts your answer."
                            })
                            Text("He warns you to keep your distance from the other newcomers and offers you a seat.")
                            Button(onClick = { navigate(NOGAS_BAR) }) { Text("Continue") }
                        } else if (current == NOGAS_BAR) {
                            Text("Nogas Bar", style = MaterialTheme.typography.headlineMedium)
                            val knownName = draft.name.takeIf { save.getBoolean("story.toldFrankName", false) && it.isNotBlank() }
                            Text(if (knownName != null) "Frank greets you by name: $knownName." else "Frank asks what he can get you.")
                            Button(onClick = { navigate(FRANK_TALK) }) { Text("Talk to Frank") }
                            Button(onClick = { navigate(BAR_MENU) }) { Text("Order something") }
                            Text("Time: %02d:%02d".format(clockMinutes / 60, clockMinutes % 60))
                            TextButton(onClick = { waitAtBar() }) { Text("Pass one hour") }
                            Button(onClick = { navigate(NOGAS_TOWN) }) { Text("Leave the bar") }
                        } else if (current == FRANK_TALK) {
                            Text("Talk to Frank", style = MaterialTheme.typography.headlineMedium)
                            Button(onClick = { navigate(FRANK_CPU) }) { Text("Ask about the Tower City CPU") }
                            Button(onClick = { navigate(FRANK_PARENTS) }) { Text("Ask about your parents") }
                            TextButton(onClick = { navigate(NOGAS_BAR) }) { Text("Back to the bar") }
                        } else if (current == FRANK_CPU || current == FRANK_PARENTS) {
                            Text("Frank", style = MaterialTheme.typography.headlineMedium)
                            Text(if (current == FRANK_CPU) "Frank hasn't heard of the CPU. He suggests asking travelling merchants."
                                else "Frank hasn't seen your parents, but offers to ask the townsfolk to keep an eye out.")
                            Button(onClick = { navigate(FRANK_TALK) }) { Text("Continue") }
                        } else if (current == BAR_MENU) {
                            Text("Order at Nogas", style = MaterialTheme.typography.headlineMedium)
                            Text("Gunpowder: $gunpowder g")
                            val receipt = orderMessage
                            if (receipt == null) {
                                Button(onClick = { placeOrder(water = true) }) { Text("Fill your canteen · 3 g") }
                                Button(onClick = { placeOrder(water = false) }) { Text("Order a meal · 5 g") }
                            } else Text(receipt)
                            TextButton(onClick = { navigate(NOGAS_BAR) }) { Text("Back to the bar") }
                        } else if (current == NOGAS_TOWN) {
                            Text("Town of Nogas", style = MaterialTheme.typography.headlineMedium)
                            Text("The bar, Johnny's shop, and the farmland surround the old gas station.")
                            Button(onClick = { navigate(NOGAS_BAR) }) { Text("Enter the bar") }
                            Button(onClick = { navigate(JOHNNY_SHOP) }) { Text("Visit Johnny's Buy & Sell") }
                        } else if (current == JOHNNY_SHOP) {
                            Text("Johnny's Buy & Sell", style = MaterialTheme.typography.headlineMedium)
                            if (clockMinutes / 60 in 7..23) {
                                Text("Johnny offers to trade supplies for gunpowder.")
                                Button(onClick = { navigate(JOHNNY_BUY) }) { Text("Buy supplies") }
                            } else Text("The shop is locked. Johnny opens at 07:00.")
                            TextButton(onClick = { navigate(NOGAS_TOWN) }) { Text("Leave") }
                        } else if (current == JOHNNY_BUY) {
                            Text("Buy supplies", style = MaterialTheme.typography.headlineMedium)
                            Text("Gunpowder: $gunpowder g")
                            ShopItem.entries.forEach { item ->
                                Button(onClick = { buy(item) }) { Text("${item.label} · ${item.price} g") }
                            }
                            shopMessage?.let { Text(it) }
                            TextButton(onClick = { navigate(JOHNNY_SHOP) }) { Text("Back to the shop") }
                        } else if (current == RUN) {
                            val survives = effective(Attribute.CONSTITUTION) >= 7
                            Text("Run away", style = MaterialTheme.typography.headlineMedium)
                            Text("You take 50 damage while fleeing. Current health: $health.")
                            if (survives) Button(onClick = { navigate(RUN_END) }) { Text("Continue") }
                            else Text("Constitution check failed. The next passage on this branch is not yet available.")
                        } else {
                            val hidden = current == HIDE && effective(Attribute.DEXTERITY) >= 6 &&
                                effective(Attribute.KEEN_SENSE) >= 7
                            Text(if (hidden) "You find cover" else "The figures approach", style = MaterialTheme.typography.headlineMedium)
                            Text(when {
                                hidden -> "You reach a hollow unseen. As the group moves past, you hear two shots."
                                current == HIDE -> "You cannot reach cover in time. The group notices you."
                                else -> "You wait. The group notices and approaches you."
                            })
                            if (hidden) Button(onClick = { navigate(STAY_HIDDEN) }) { Text("Stay put") }
                            else Button(onClick = { navigate(RUN) }) { Text("Run away") }
                            Text("Other choices in this branch are not yet available.")
                        }
                    }
                }
            }
        }
    }
}
