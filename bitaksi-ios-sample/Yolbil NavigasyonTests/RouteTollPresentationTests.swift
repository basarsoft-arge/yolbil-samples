import Testing
import YolbilMobileSDK
@testable import Yolbil_Navigasyon

struct RouteTollPresentationTests {
    @Test @MainActor func listenerInitializesNativeDirectorAndRetainsCallback() throws {
        var calls = 0
        let listener = try #require(RouteTollResultsListener { calls += 1 })
        #expect(listener.getCptr() != nil)
        listener.onTollResultsChanged()
        #expect(calls == 1)
    }

    @Test @MainActor func popupInitializesNativeDirectorAndRendersPrice() throws {
        let provider = try #require(TollRoutePopupStyleProvider(prices: ["150 TL"]))
        #expect(provider.getCptr() != nil)
        let style = try #require(provider.onCreateStyle(0, durationSeconds: 1200,
            distanceMeters: 10000, selected: true, recommended: false,
            savingsSeconds: 0, dpToPX: 1))
        #expect(style.getBitmap() != nil)
    }

    @Test @MainActor func popupWithoutTollResultStillRendersDuration() throws {
        let provider = try #require(TollRoutePopupStyleProvider(prices: []))
        let style = try #require(provider.onCreateStyle(0, durationSeconds: 1200,
            distanceMeters: 10000, selected: false, recommended: false,
            savingsSeconds: 0, dpToPX: 1))
        #expect(style.getBitmap() != nil)
    }
}
