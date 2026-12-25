package com.callmetrinity.fuoco.player

import kotlin.random.Random

/** Positions de la file, mélangées après [activeIndex]. Ce qui est déjà passé ne bouge pas. */
fun shuffledOrder(size: Int, activeIndex: Int, random: Random = Random): List<Int> {
    val firstToShuffle = activeIndex + 1
    return (0 until firstToShuffle) + (firstToShuffle until size).shuffled(random)
}

/**
 * Positions de la file remises dans l'ordre [original]. Les morceaux ajoutés depuis passent en
 * fin, ceux retirés sont ignorés, et un morceau présent deux fois le reste.
 */
fun restoredOrder(current: List<String>, original: List<String>): List<Int> {
    val positions = HashMap<String, ArrayDeque<Int>>()
    current.forEachIndexed { index, id -> positions.getOrPut(id, ::ArrayDeque).addLast(index) }
    val restored = original.mapNotNull { positions[it]?.removeFirstOrNull() }
    val placed = restored.toHashSet()
    return restored + current.indices.filter { it !in placed }
}
