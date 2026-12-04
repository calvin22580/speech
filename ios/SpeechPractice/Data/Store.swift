import Combine
import Foundation
import SpeechCore
import StoreKit

/// Purchases through the App Store (yearly Family and Therapist plans, each with a free week set up in App Store Connect).
/// The store is the only thing asked: there is no account and no server of ours. What is owned is copied into the local
/// database so the app still knows offline.
@MainActor
final class Store: ObservableObject {
    @Published private(set) var products: [StoreKit.Product] = []
    @Published private(set) var busy = false
    @Published var message: String?
    private var updates: Task<Void, Never>?
    private weak var app: AppState?
    /// A few days' leeway so a renewal that happens while the device is offline does not lock a child out.
    private static let graceMs: Int64 = 3 * 24 * 3600 * 1000

    func start(_ app: AppState) {
        guard self.app == nil else { return }
        self.app = app
        updates = Task { [weak self] in
            for await _ in StoreKit.Transaction.updates { await self?.refresh() }
        }
        Task { await load(); await refresh() }
    }

    func load() async {
        if !products.isEmpty { return }
        let found = (try? await StoreKit.Product.products(for: Plans.products)) ?? []
        products = found.sorted { $0.price < $1.price }
    }

    func product(_ plan: Plan) -> StoreKit.Product? { products.first { Plans.planFor($0.id) == plan } }

    /// The price as the store shows it for this country, or the standard wording if the store cannot be reached.
    func price(_ plan: Plan) -> String {
        if let p = product(plan) { return "\(p.displayPrice) a year" }
        return plan == .family ? Plans.familyPrice : Plans.therapistPrice
    }

    func buy(_ plan: Plan) async {
        await load()
        guard let p = product(plan) else {
            message = "The shop could not be reached. Check the internet connection and try again."
            return
        }
        busy = true
        defer { busy = false }
        do {
            switch try await p.purchase() {
            case .success(let checked):
                if case .verified(let t) = checked {
                    await t.finish()
                    await refresh()
                    message = "Thank you. The \(Plans.name(plan)) plan is now switched on."
                } else {
                    message = "The purchase could not be checked, so nothing has been unlocked."
                }
            case .pending:
                message = "The purchase is waiting for approval. It will switch on by itself once approved."
            case .userCancelled:
                break
            @unknown default:
                break
            }
        } catch {
            message = "The purchase did not go through. You have not been charged."
        }
    }

    func restore() async {
        busy = true
        defer { busy = false }
        try? await AppStore.sync()
        let plan = await refresh()
        message = plan == .free ? "No purchase was found for this Apple account." : "Purchases restored. The \(Plans.name(plan)) plan is switched on."
    }

    /// Reads what this Apple account owns right now and records it.
    @discardableResult
    func refresh() async -> Plan {
        var best = Plan.free
        var until: Int64?
        for await result in StoreKit.Transaction.currentEntitlements {
            guard case .verified(let t) = result, t.revocationDate == nil else { continue }
            let plan = Plans.planFor(t.productID)
            if plan == .therapist || (plan == .family && best == .free) {
                best = plan
                until = t.expirationDate.map { Int64($0.timeIntervalSince1970 * 1000) + Store.graceMs }
            }
        }
        app?.setStorePlan(best, validUntil: until)
        return best
    }
}
