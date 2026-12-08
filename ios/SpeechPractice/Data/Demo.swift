import Foundation
import SpeechCore

extension AppState {
    /// Adds a child called "Demo" with about four weeks of made-up practice, for testers (development builds only).
    /// Rewards are worked out with the real reward rules, so the sticker book and worlds look as they would after real play.
    @discardableResult
    func addDemoChild() -> Profile {
        let day: Int64 = 86_400_000
        let used = Set(repo.profiles(includeArchived: true).map(\.avatarId))
        let avatar = pack.avatars.first { !used.contains($0.id) } ?? pack.avatars[0]
        var p = repo.createProfile(nickname: DemoData.nickname, avatarId: avatar.id, group: "Demo group", ageBand: nil)
        let now = Dates.nowMs()
        let tz = tzOffsetMin(ms: now)
        let targets = DemoData.targets(pack, profileId: p.id, startedAt: now - 35 * day, newId: repo.newId)
        for t in targets { repo.saveTarget(t) }
        let h = DemoData.history(profileId: p.id, targets: targets, engine: engine, ageBand: p.ageBand, nowMs: now, tzOffsetMin: tz,
                                 appVersion: appVersion, contentVersion: pack.version, newId: repo.newId)
        repo.importHistory(h.sessions, h.trials)
        if let t = targets.first {
            for c in DemoData.checks(pack, target: t, nowMs: now, tzOffsetMin: tz, newId: repo.newId) { repo.saveCheckResult(c) }
        }

        var state = repo.rewards(p.id)
        var perDay: [String: Int] = [:]
        for s in h.sessions.sorted(by: { $0.startedAt < $1.startedAt }) {
            let st = h.trials.filter { $0.sessionId == s.id }
            guard let dayKey = st.first?.localDay else { continue }
            let today = (perDay[dayKey] ?? 0) + st.count
            perDay[dayKey] = today
            state = rewards.applyGame(state, trialsCompleted: st.count, finished: true, todayTrials: today, dailyGoal: p.settings.dailyGoal, today: dayKey).state
        }
        repo.saveRewards(state)
        p.lastPlayedAt = h.trials.map(\.completedAt).max()
        repo.saveProfile(p)
        changed()
        return p
    }
}
