//
//  AppUpdateViewModel.swift
//  Yolbil Navigasyon
//

import Foundation

@MainActor
final class AppUpdateViewModel: ObservableObject {
    @Published var activeUpdate: AppUpdateResult?
    @Published private(set) var activeReleaseNote: ReleaseNoteDTO?

    private let updateManager: AppUpdateManager
    private let userDefaults: UserDefaults
    private var hasChecked = false
    private var hasCheckedReleaseNotes = false

    private static let lastShownReleaseNoteKey = "last_shown_release_note_id"
    private static var shownReleaseNoteIDs = Set<String>()

    init(
        updateManager: AppUpdateManager = AppUpdateManager(),
        userDefaults: UserDefaults = .standard
    ) {
        self.updateManager = updateManager
        self.userDefaults = userDefaults
    }

    func checkForUpdateIfNeeded() async {
        guard !hasChecked else { return }
        hasChecked = true

        guard let result = await updateManager.checkForUpdate(),
              result.updateType != .none else {
            return
        }

        activeUpdate = result
    }

    func dismissOptionalUpdate() {
        guard activeUpdate?.forceUpdate == false else { return }
        activeUpdate = nil
    }

    func checkForReleaseNoteIfNeeded() async {
        guard !hasCheckedReleaseNotes else { return }
        hasCheckedReleaseNotes = true

        guard let releaseNote = await updateManager.getReleaseNote() else { return }

        let wasShownBefore = releaseNote.showOncePerVersion &&
            userDefaults.string(forKey: Self.lastShownReleaseNoteKey) == releaseNote.id
        guard !wasShownBefore,
              !Self.shownReleaseNoteIDs.contains(releaseNote.id) else {
            return
        }

        Self.shownReleaseNoteIDs.insert(releaseNote.id)
        activeReleaseNote = releaseNote
    }

    func dismissReleaseNote() {
        guard let releaseNote = activeReleaseNote else { return }
        if releaseNote.showOncePerVersion {
            userDefaults.set(releaseNote.id, forKey: Self.lastShownReleaseNoteKey)
        }
        activeReleaseNote = nil
    }
}
