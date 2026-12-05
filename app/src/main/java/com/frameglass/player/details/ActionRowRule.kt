package com.frameglass.player.details

/**
 * How the action row of Details shares its width between Play and Save (phone check of 2026-12-05). The row is
 * Play, Save, the rating star and More. Since the star joined it, a narrow phone no longer has room for both
 * labels, and Save showed a plus and an ellipsis. A label is never cut: where both do not fit, Save becomes a
 * round button like the star and More, and Play takes the room.
 *
 * Pure, in any one unit of length, so it is tested without a phone.
 */
internal object ActionRowRule {
    /** How much wider than Save the Play pill is where there is room for both at their usual shares. */
    const val PlayShare = 1.25f

    /** The widths of the two, and whether Save is the round button with its icon alone. */
    data class Widths(val play: Float, val save: Float, val saveAsIcon: Boolean)

    /**
     * [room] is what the row has for Play and Save together, with the [gap] between them. [playNeeds] and
     * [saveNeeds] are the widths at which each shows its label whole, and [round] is the size of a round button.
     *
     * With room to spare the two keep their usual shares. With less, Save takes exactly what its label needs and
     * Play the rest, as long as Play's label still fits. With less than that, Save is the round button. Play then
     * has all the room there is, which is the most a long label such as "Play S1 E3" can be given.
     */
    fun widths(room: Float, gap: Float, playNeeds: Float, saveNeeds: Float, round: Float): Widths {
        val shared = (room - gap).coerceAtLeast(0f)
        val playShare = shared * PlayShare / (PlayShare + 1f)
        val saveShare = shared - playShare
        return when {
            playShare >= playNeeds && saveShare >= saveNeeds -> Widths(playShare, saveShare, saveAsIcon = false)
            playNeeds + saveNeeds <= shared -> Widths(shared - saveNeeds, saveNeeds, saveAsIcon = false)
            else -> Widths((shared - round).coerceAtLeast(0f), round, saveAsIcon = true)
        }
    }
}
