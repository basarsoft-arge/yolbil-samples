//
//  FavoriteEtaStore.swift
//  Yolbil Navigasyon
//
//  Shared, persisted cache of favorite travel times so that any screen showing
//  favorites has a value to render the moment it opens instead of after the
//  matrix request comes back.
//

import Foundation
import CoreLocation
import Combine

final class FavoriteEtaStore: ObservableObject {
    static let shared = FavoriteEtaStore()

    /// Travel time in minutes keyed by SearchResult.etaKey().
    @Published private(set) var minutes: [String: Int] = [:]

    private let searchService = SearchService()
    private let defaults = UserDefaults.standard
    private let minutesKey = "favorite_eta_minutes"
    private let updatedAtKey = "favorite_eta_updated_at"
    /// Cached values older than this are dropped rather than shown as current.
    private let maxCacheAge: TimeInterval = 15 * 60
    /// A refresh is skipped while the inputs are unchanged and the values are still fresh.
    private let refreshInterval: TimeInterval = 60

    /// Distance the user has to cover before the cached durations are recomputed in the background.
    private let warmUpDistanceMeters: CLLocationDistance = 250

    private var signature: String?
    private var lastRefreshedAt: Date?
    private var isFetching = false
    private var warmUpLocation: CLLocation?
    private var locationSubscription: AnyCancellable?
    private let lock = NSLock()

    private init() {
        loadPersisted()
        observeLocation()
    }

    /// Fills the cache before any favorite screen is opened, so the first open already has values.
    /// Refreshes on the first fix and then only after the user has actually moved.
    private func observeLocation() {
        locationSubscription = LocationManager.shared.$currentLocation
            .compactMap { $0 }
            .sink { [weak self] location in
                guard let self else { return }
                if let previous = self.warmUpLocation,
                   location.distance(from: previous) < self.warmUpDistanceMeters {
                    return
                }
                self.warmUpLocation = location
                self.refresh()
            }
    }

    // MARK: - Reading

    func minutes(for favorite: SearchResult) -> Int? {
        return minutes[favorite.etaKey()]
    }

    // MARK: - Refreshing

    /// Recomputes travel times for every stored favorite, including home and work.
    /// Cheap to call on every screen appearance: it returns immediately when the inputs
    /// and the cached values are still current.
    /// - Parameter force: Ignores the dedup window, for an explicit pull to refresh.
    func refresh(force: Bool = false) {
        guard let currentLocation = LocationManager.shared.currentLocation?.coordinate else { return }

        let targets = currentTargets()
        guard !targets.isEmpty else {
            apply([:], signature: nil)
            return
        }

        let profile = SettingsManager.shared.routeType
        let avoidPrivateRoads = SettingsManager.shared.avoidPrivateRoadsEnabled
        let newSignature = Self.signature(
            currentLocation: currentLocation,
            targets: targets,
            profile: profile,
            avoidPrivateRoads: avoidPrivateRoads
        )

        lock.lock()
        let isStale = lastRefreshedAt.map { Date().timeIntervalSince($0) > refreshInterval } ?? true
        let shouldFetch = force || signature != newSignature || isStale
        if !shouldFetch || isFetching {
            lock.unlock()
            return
        }
        isFetching = true
        lock.unlock()

        FavoriteEtaService.shared.fetchFavoriteEtas(
            favorites: targets,
            currentPosition: currentLocation,
            profile: profile,
            avoidPrivateRoads: avoidPrivateRoads
        ) { [weak self] etaMap in
            guard let self else { return }
            self.lock.lock()
            self.isFetching = false
            self.lock.unlock()
            // An empty result means the request failed or nothing was reachable; the previous
            // values stay on screen rather than blanking every favorite.
            guard !etaMap.isEmpty else { return }
            self.apply(etaMap, signature: newSignature)
        }
    }

    /// Drops cached values, for use when favorites are deleted or the user signs out.
    func clear() {
        apply([:], signature: nil)
    }

    // MARK: - Targets

    /// Home, work and the plain favorites, matching what the favorite screens list.
    private func currentTargets() -> [SearchResult] {
        let all = [searchService.getHomeFavorite(), searchService.getWorkFavorite()].compactMap { $0 }
            + searchService.getFavorites()
        var seen = Set<String>()
        return all.filter { favorite in
            guard favorite.coordinate.latitude != 0.0 || favorite.coordinate.longitude != 0.0 else { return false }
            return seen.insert(favorite.etaKey()).inserted
        }
    }

    private static func signature(
        currentLocation: CLLocationCoordinate2D,
        targets: [SearchResult],
        profile: String,
        avoidPrivateRoads: Bool
    ) -> String {
        return String(
            format: "%.5f,%.5f|%@|profile=%@|privateRoads=%d",
            currentLocation.longitude,
            currentLocation.latitude,
            targets.map { $0.etaKey() }.joined(separator: "|"),
            profile,
            avoidPrivateRoads ? 1 : 0
        )
    }

    // MARK: - Persistence

    private func apply(_ etaMap: [String: Int], signature newSignature: String?) {
        let publish = { [weak self] in
            guard let self else { return }
            self.minutes = etaMap
            self.signature = newSignature
            self.lastRefreshedAt = etaMap.isEmpty ? nil : Date()
            self.persist(etaMap)
        }
        if Thread.isMainThread {
            publish()
        } else {
            DispatchQueue.main.async(execute: publish)
        }
    }

    private func persist(_ etaMap: [String: Int]) {
        if etaMap.isEmpty {
            defaults.removeObject(forKey: minutesKey)
            defaults.removeObject(forKey: updatedAtKey)
            return
        }
        defaults.set(etaMap, forKey: minutesKey)
        defaults.set(Date().timeIntervalSince1970, forKey: updatedAtKey)
    }

    private func loadPersisted() {
        let updatedAt = defaults.double(forKey: updatedAtKey)
        guard updatedAt > 0,
              Date().timeIntervalSince1970 - updatedAt <= maxCacheAge,
              let stored = defaults.dictionary(forKey: minutesKey) as? [String: Int] else {
            return
        }
        minutes = stored
    }
}
