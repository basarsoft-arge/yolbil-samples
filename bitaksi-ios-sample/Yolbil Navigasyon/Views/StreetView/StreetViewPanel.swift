//
//  StreetViewPanel.swift
//  Yolbil Navigasyon
//
//  Android karsiligi: app/src/main/java/com/basarsoft/connectedyolbil/streetview/
//  StreetViewUi.kt (53-street-view).
//

import SwiftUI
import YolbilMobileSDK

/// Yerlesim olculeri. Generic `StreetViewHost` uzerinden okunamadigi icin
/// (Content cikarsanamiyor) ayri bir yerde duruyor.
private enum StreetViewMetrics {
    /// Konum cubugunun guvenli alan haric yuksekligi.
    static let locationBarHeight: CGFloat = 86
}

// MARK: - Goruntuleyici sarmalayicisi

/// `YBStreetViewPanoramaView`i SwiftUI'ye tasir.
///
/// Gorunum **bir kez** olusturulup tutulur. SwiftUI agacindan cikip girerse
/// icindeki WKWebView ve WebGL baglami bastan kurulur; bu yuzden panel
/// kapaliyken de agacta kalir, yalniz yuksekligi sifirlanir (bkz. StreetViewHost).
private struct StreetViewPanoramaRepresentable: UIViewRepresentable {
    let viewer: YBStreetViewPanoramaView

    func makeUIView(context: Context) -> YBStreetViewPanoramaView { viewer }
    func updateUIView(_ uiView: YBStreetViewPanoramaView, context: Context) { }
}

// MARK: - Panorama bolmesi

private struct StreetViewPanoramaPane: View {
    @ObservedObject var session: StreetViewSession
    let viewer: YBStreetViewPanoramaView
    /// Panorama ekranin tepesinde oldugunda tarih ve dugmeler durum cubugunun
    /// (ve Dynamic Island'in) altinda kalmasin. Android'de .statusBarsPadding().
    let topInset: CGFloat

    var body: some View {
        ZStack {
            Color(red: 0.094, green: 0.137, blue: 0.176) // #18232D
            StreetViewPanoramaRepresentable(viewer: viewer)

            if session.loading {
                // Yukleme sirasinda dokunmalar panoramaya gecmesin.
                Color.black.opacity(0.13)
                    .contentShape(Rectangle())
                    .onTapGesture { }
                    .overlay(
                        ProgressView()
                            .progressViewStyle(.circular)
                            .tint(Color(red: 0.18, green: 0.565, blue: 1))
                            .padding(14)
                            .background(Color.white.opacity(0.937))
                            .clipShape(Circle())
                    )
            }

            VStack {
                HStack(alignment: .top) {
                    if let captureDate = formatCaptureMonth(session.panorama?.getCaptureDate()) {
                        Text(captureDate)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundColor(.white)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(Color.black.opacity(0.6))
                            .clipShape(Capsule())
                    }
                    Spacer(minLength: 8)
                    HStack(spacing: 8) {
                        // Pusula: ibre kuzeyin ekrandaki yerini gosterir (bakis
                        // acisinin tersi), dokununca bakis kuzeye cevrilir.
                        StreetViewRoundButton(
                            systemName: "location.north.fill",
                            label: "Kuzeye döndür",
                            rotation: -session.cameraHeading
                        ) { session.faceNorth() }

                        StreetViewRoundButton(
                            systemName: "xmark",
                            label: "Street View'u kapat"
                        ) { session.closePanorama() }
                    }
                }
                Spacer(minLength: 0)
                HStack {
                    Spacer(minLength: 0)
                    StreetViewRoundButton(
                        systemName: session.expanded
                            ? "arrow.down.right.and.arrow.up.left"
                            : "arrow.up.left.and.arrow.down.right",
                        label: session.expanded ? "Küçült" : "Tam ekran"
                    ) { session.toggleExpanded() }
                }
            }
            .padding(12)
            .padding(.top, topInset)
        }
        .clipped()
    }
}

/// ISO cekim tarihini veya ay/yil bilgisini "Eylül 2026" bicimine cevirir.
private func formatCaptureMonth(_ captureDate: String?) -> String? {
    guard let raw = captureDate?.trimmingCharacters(in: .whitespacesAndNewlines),
          !raw.isEmpty else { return nil }
    let locale = Locale(identifier: "tr_TR")
    // Servisin yazi bicimi Turkce cozulur; gosterim uygulama dilinde yapilir.
    let displayLocale = Locale(identifier: SettingsManager.shared.systemLanguage)

    let output = DateFormatter()
    output.locale = displayLocale
    output.setLocalizedDateFormatFromTemplate("LLLL yyyy")

    // Once "2026-09" / "2026-09-14" bicimi.
    let iso = DateFormatter()
    iso.locale = Locale(identifier: "en_US_POSIX")
    iso.dateFormat = "yyyy-MM"
    if raw.count >= 7, let date = iso.date(from: String(raw.prefix(7))) {
        return output.string(from: date).capitalizedFirst(displayLocale)
    }

    // Sonra servisin yazi olarak verdigi "Eylul 2026" bicimi.
    let textual = DateFormatter()
    textual.locale = locale
    textual.dateFormat = "MMMM yyyy"
    if let date = textual.date(from: raw) {
        return output.string(from: date).capitalizedFirst(displayLocale)
    }
    return nil
}

private extension String {
    func capitalizedFirst(_ locale: Locale) -> String {
        guard let first else { return self }
        return String(first).uppercased(with: locale) + dropFirst()
    }
}

// MARK: - Yuvarlak dugme

/// Panorama uzerindeki yuvarlak dugmeler; referans arayuzle ayni gorunum.
private struct StreetViewRoundButton: View {
    let systemName: String
    let label: LocalizedStringKey
    var rotation: Double = 0
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 17, weight: .semibold))
                .foregroundColor(.white)
                .rotationEffect(.degrees(rotation))
                .frame(width: 40, height: 40)
                .background(Color.black.opacity(0.8))
                .clipShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

// MARK: - Konum cubugu

/// Ekranin en altindaki "bulundugum yer" cubugu: yol adi ve ters geokodlanmis
/// adres. Street View acikken uygulamanin kendi alt paneli gizleniyor; onun
/// yerini bu cubuk aliyor.
private struct StreetViewLocationBar: View {
    @ObservedObject var session: StreetViewSession
    /// Ev gostergesi serididir; Android'deki navigationBarsPadding() gibi
    /// arka planin ICINDE kalir, yoksa cubugun altinda saydam bir serit
    /// kaliyor ve yazi ekranin dibine degiyormus gibi duruyordu.
    let bottomInset: CGFloat

    private var streetName: String {
        session.displayStreetName?.trimmingCharacters(in: .whitespaces) ?? ""
    }

    private var address: String {
        guard let value = session.address?.trimmingCharacters(in: .whitespaces),
              !value.isEmpty, value != streetName else { return "" }
        return value
    }

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "mappin.and.ellipse")
                .font(.system(size: 19, weight: .medium))
                .foregroundColor(AppColors.controlAccent)
                .frame(width: 40, height: 40)
                .background(AppColors.controlInset)
                .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))

            VStack(alignment: .leading, spacing: 2) {
                Text(streetName.isEmpty ? String(localized: "Sokak görüntüsü", bundle: LanguageChangeHelper.bundle) : streetName)
                    .font(.system(size: 19, weight: .bold))
                    .foregroundColor(AppColors.controlForeground)
                    .lineLimit(1)
                    .truncationMode(.tail)

                // Adres uzunlugu degisse de cubugun yuksekligi sabit kalir;
                // dis cerceve zaten sabitliyor.
                Text(address)
                    .font(.system(size: 12.5, weight: .medium))
                    .foregroundColor(AppColors.controlMuted)
                    .lineSpacing(3)
                    .lineLimit(2)
                    .truncationMode(.tail)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 12)
        .frame(height: StreetViewMetrics.locationBarHeight, alignment: .top)
        .frame(maxWidth: .infinity)
        .padding(.bottom, bottomInset)
        .background(
            UnevenRoundedRectangleShape(topLeft: 20, topRight: 20)
                .fill(AppColors.controlSurface)
        )
        .overlay(
            UnevenRoundedRectangleShape(topLeft: 20, topRight: 20)
                .stroke(AppColors.controlBorder, lineWidth: 1)
        )
        .clipShape(UnevenRoundedRectangleShape(topLeft: 20, topRight: 20))
        .shadow(color: .black.opacity(0.14), radius: 8, y: -2)
    }
}

// MARK: - Ipucu ve bildirim

/// Kapsama kipinin ipucu. Ayri Street View dugmesi yok; kip harita katmanlari
/// sayfasindaki "Street View" anahtariyla aciliyor.
private struct StreetViewPickingHint: View {
    @ObservedObject var session: StreetViewSession

    var body: some View {
        if session.mode == .picking {
            Text(session.loading ? "Sokak görüntüsü aranıyor…" : "Mavi sokaklardan birine dokunun")
                .font(.system(size: 13))
                .foregroundColor(.white)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(Color.black.opacity(0.8))
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
    }
}

/// Ortak bildirim katmani: bolunmus ve genisletilmis gorunumde ayni yerde kalir.
private struct StreetViewMessageOverlay: View {
    @ObservedObject var session: StreetViewSession

    var body: some View {
        if let message = session.message {
            HStack(alignment: .center, spacing: 12) {
                Image(systemName: "info.circle")
                    .font(.system(size: 23, weight: .semibold))
                    .foregroundColor(Color(hex: 0x9ED6FF))
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 6) {
                    Text("Sokak Görünümü")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(.white)
                    Text(message)
                        .font(.system(size: 14))
                        .foregroundColor(Color(hex: 0xCEDBE4))
                        .multilineTextAlignment(.leading)
                        .lineSpacing(3)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Button { session.dismissMessage() } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 16, weight: .medium))
                        .foregroundColor(Color(hex: 0xCEDBE4))
                        .frame(width: 40, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Uyarıyı kapat")
            }
            .padding(.leading, 16)
            .padding(.trailing, 8)
            .padding(.vertical, 12)
            .background(Color(hex: 0x193446))
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .stroke(Color(hex: 0x496174), lineWidth: 1)
            )
            .shadow(color: .black.opacity(0.18), radius: 8, y: 3)
            .transition(.move(edge: .top).combined(with: .opacity))
            .task(id: message) {
                do {
                    try await Task.sleep(nanoseconds: 2_500_000_000)
                } catch { return }
                if session.message == message { session.dismissMessage() }
            }
        }
    }
}

/// Icerigi panorama acikken gizler. Android karsiligi MapScreenMapContent'teki
/// `hideMapControls = streetViewOpen`: yakinlastirma, konum ve rota dugmeleri
/// bolunmus gorunumde haritanin yarisini kapatiyordu. Oturum ayri bir
/// ObservableObject oldugu icin gorunurluk burada gozlenir.
struct HiddenWhileStreetViewOpen<Content: View>: View {
    @ObservedObject var session: StreetViewSession
    @ViewBuilder var content: () -> Content

    var body: some View {
        if session.mode != .open {
            content()
        }
    }
}

// MARK: - Yerlesim

/// Street View'u harita ekranina yerlestirir.
///
/// Kapaliyken harita yerlesimi hic degismez. Panorama acildiginda ekran ikiye
/// bolunur: Street View ustte (yatayda solda), harita diger yarida. Harita
/// yalniz bu anda yeniden olculur, kapsama kipine gecerken degil.
struct StreetViewHost<Content: View>: View {
    @ObservedObject var session: StreetViewSession
    @ViewBuilder var content: () -> Content

    @Environment(\.scenePhase) private var scenePhase
    @State private var viewer = YBStreetViewPanoramaView()

    var body: some View {
        GeometryReader { geometry in
            // Olcum guvenli alanin ICINDE yapilir: harita ekrani ve onun kendi
            // bindirmeleri (zoom, konum, rota dugmeleri, arama paneli) tam
            // olarak StreetViewHost hic yokmus gibi yerlesir. Daha once burayi
            // tam ekran olcuyorduk; dibe yaslanan dugmeler guvenli alan kadar
            // asagi kayip arama panelinin altinda kaliyordu.
            //
            // Tasmasi gereken iki parca kendi kenarini ayrica tasar: panorama
            // tepeyi, adres cubugu da ev gostergesi seridini kaplar.
            let insets = geometry.safeAreaInsets
            let safeTop = insets.top
            let safeBottom = insets.bottom
            let open = session.mode == .open

            // Panorama acikken ekrani tam olarak bolmek icin tam ekran
            // olcusuyle calisiriz (kapsayici o anda safe area'yi yok sayar).
            // Kapaliyken olcu uygulamanin kendi guvenli alanidir: aksi halde
            // dibe yaslanan zoom/konum/rota dugmeleri inset kadar asagi kayip
            // arama panelinin altinda kaliyordu.
            let size = open
                ? CGSize(
                    width: geometry.size.width + insets.leading + insets.trailing,
                    height: geometry.size.height + safeTop + safeBottom
                  )
                : geometry.size
            let landscape = size.width > size.height
            let expanded = open && session.expanded
            let sideBySide = open && landscape

            let barHeight = StreetViewMetrics.locationBarHeight
            let splitX = sideBySide ? size.width / 2 : 0
            let splitY = (open && !landscape) ? size.height / 2 : 0
            let mapWidth = size.width - splitX
            let mapHeight = size.height - splitY
            let cardWidth = (sideBySide && !expanded) ? mapWidth : size.width

            let panoramaWidth = (sideBySide && !expanded) ? splitX : size.width
            let panoramaHeight: CGFloat = {
                guard open else { return 0 }
                if expanded { return max(size.height - barHeight - safeBottom, 0) }
                return sideBySide ? size.height : splitY
            }()

            ZStack(alignment: .topLeading) {
                // Harita. Tam ekranda bile sifir olmayan bolunmus olculerini
                // korur; yalniz panorama buyur, haritanin yuzeyi bagli kalir.
                content()
                    .frame(width: mapWidth, height: mapHeight)
                    .overlay(alignment: .top) {
                        if !expanded {
                            StreetViewPickingHint(session: session)
                                .padding(.top, open ? 12 + safeTop : 12)
                        }
                    }
                    .offset(x: splitX, y: splitY)

                // Panorama her zaman agacta kalir; kapaliyken yuksekligi sifir.
                // Panorama her zaman agacta kalir; kapaliyken yuksekligi sifir.
                StreetViewPanoramaPane(session: session, viewer: viewer, topInset: safeTop)
                    .frame(width: panoramaWidth, height: panoramaHeight)
                    .opacity(open ? 1 : 0)
                    .allowsHitTesting(open)

                if open {
                    StreetViewLocationBar(session: session, bottomInset: safeBottom)
                        .frame(width: cardWidth, height: barHeight + safeBottom, alignment: .top)
                        .offset(
                            x: (sideBySide && !expanded) ? splitX : 0,
                            y: size.height - barHeight - safeBottom
                        )
                }
            }
            .overlay(alignment: .top) {
                StreetViewMessageOverlay(session: session)
                    .frame(maxWidth: 560)
                    .padding(.horizontal, 16)
                    .padding(.top, open ? safeTop + 12 : 12)
            }
            .animation(.easeInOut(duration: 0.2), value: session.message)
            .animation(.easeInOut(duration: 0.22), value: open)
            .animation(.easeInOut(duration: 0.22), value: expanded)
            .ignoresSafeArea(edges: open ? .all : [])
        }
        .onAppear {
            session.attachViewer(viewer)
            session.prewarm()
        }
        .onDisappear {
            session.detachViewer()
            session.release()
            viewer.close()
        }
        .onChange(of: scenePhase) { phase in
            switch phase {
            case .active: viewer.resume()
            case .background, .inactive: viewer.pause()
            @unknown default: break
            }
        }
    }
}
