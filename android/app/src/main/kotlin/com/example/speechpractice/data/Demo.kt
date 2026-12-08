package com.example.speechpractice.data

import com.example.speechpractice.AppState
import com.example.speechpractice.core.DemoData
import com.example.speechpractice.core.Profile

/**
 * Adds a child called "Demo" with about four weeks of made-up practice, for testers (development builds only).
 * Rewards are worked out with the real reward rules, so the sticker book and worlds look as they would after real play.
 */
fun AppState.addDemoChild(): Profile {
    val day = 86_400_000L
    val used = repo.profiles(includeArchived = true).map { it.avatarId }.toSet()
    val avatar = pack.avatars.firstOrNull { it.id !in used } ?: pack.avatars.first()
    val p = repo.createProfile(DemoData.NICKNAME, avatar.id, "Demo group", null)
    val now = System.currentTimeMillis()
    val tz = tzOffsetMin(now)
    val targets = DemoData.targets(pack, p.id, now - 35 * day) { repo.newId() }
    targets.forEach { repo.saveTarget(it) }
    val h = DemoData.history(p.id, targets, engine, p.ageBand, now, tz, appVersion, pack.version, { repo.newId() })
    repo.importHistory(h.sessions, h.trials)
    targets.firstOrNull()?.let { t -> DemoData.checks(pack, t, now, tz) { repo.newId() }.forEach { repo.saveCheckResult(it) } }

    var state = repo.rewards(p.id)
    val perDay = HashMap<String, Int>()
    for (s in h.sessions.sortedBy { it.startedAt }) {
        val sessionTrials = h.trials.filter { it.sessionId == s.id }
        val dayKey = sessionTrials.firstOrNull()?.localDay ?: continue
        val today = (perDay[dayKey] ?: 0) + sessionTrials.size
        perDay[dayKey] = today
        state = rewards.applyGame(state, sessionTrials.size, true, today, p.settings.dailyGoal, dayKey).state
    }
    repo.saveRewards(state)
    val last = h.trials.maxOfOrNull { it.completedAt }
    val saved = p.copy(lastPlayedAt = last)
    repo.saveProfile(saved)
    changed()
    return saved
}

