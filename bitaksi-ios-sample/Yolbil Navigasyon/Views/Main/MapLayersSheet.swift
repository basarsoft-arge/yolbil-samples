//
//  MapLayersSheet.swift
//  Yolbil Navigasyon
//
//  Harita katmanlari: tek dugme, altindan acilan sayfa.
//
//  Daha once harita tipi ve canli trafik ayarlar sayfasinin icinde, 3B ise sag
//  ustteki "2D/3B" pilinde, Street View ise kendi dugmesindeydi. Dordu de
//  haritanin ne gosterecegine karar verdigi icin tek yerde toplandi; pil ve
//  Street View dugmesi kaldirildi.
//
//  Android karsiligi: screens/map/components/MapLayersSheet.kt (53-street-view).
//

import SwiftUI

// MARK: - Dugme

/// Haritanin uzerindeki katman dugmesi.
///
/// Sayfa acikken dolu mavi: altindaki sayfanin acik oldugunu gosterir.
struct MapLayersButton: View {
    let isOpen: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            LayerStackGlyph()
                .fill(isOpen ? Color.white : AppColors.controlForeground)
                .frame(width: 22, height: 22)
                .frame(width: 46, height: 46)
                .background(isOpen ? AppColors.controlActive : AppColors.controlSurface)
                .cornerRadius(10)
                .overlay(
                    RoundedRectangle(cornerRadius: 10)
                        .stroke(AppColors.controlBorder, lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.18), radius: 3, x: 0, y: 2)
        }
        .accessibilityLabel("Harita katmanları")
    }
}

/// Dugmenin gorunurlugu Street View kipine bagli. Oturum ayri bir
/// ObservableObject oldugu icin MainMapView'den degil burada gozlenir.
struct MapLayersButtonSlot: View {
    @ObservedObject var session: StreetViewSession
    let navigating: Bool
    let isOpen: Bool
    let onTap: () -> Void

    var body: some View {
        if !navigating && session.mode != .open {
            MapLayersButton(isOpen: isOpen, action: onTap)
        }
    }
}

// MARK: - Sayfa

/// Katman sayfasi. iOS 15.6'yi destekledigimiz icin `presentationDetents`
/// kullanilamiyor; sayfa haritanin uzerine kendi yerlesimiyle biniyor.
struct MapLayersSheet: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    @ObservedObject var streetViewSession: StreetViewSession
    @ObservedObject var settingsManager = SettingsManager.shared
    var contentInsets = EdgeInsets()
    let onDismiss: () -> Void

    @Environment(\.colorScheme) private var colorScheme

    private var dark: Bool { colorScheme == .dark }

    var body: some View {
        GeometryReader { geometry in
            // Yatayda ekran alcak kaliyor: iki bolum yan yana diziliyor ve
            // kart gerekirse kayiyor. Dikeyde Android'deki gibi alt alta.
            let landscape = geometry.size.width > geometry.size.height

            // Kart ekranin altina sabitlenir ve yukari dogru buyur. Bindirme
            // haritanin guvenli alan insetli bolgesine takildigi icin olcum
            // ZStack'e degil Spacer'a birakiliyor.
            ZStack {
                Color.black.opacity(0.28)
                    .contentShape(Rectangle())
                    .onTapGesture(perform: onDismiss)

                VStack(spacing: 0) {
                    Spacer(minLength: 0)
                    card(
                        landscape: landscape,
                        width: max(0, geometry.size.width - contentInsets.leading - contentInsets.trailing)
                    )
                        .padding(.leading, contentInsets.leading)
                        .padding(.trailing, contentInsets.trailing)
                        .padding(.bottom, max(0, contentInsets.bottom - (landscape ? 20 : 34)))
                        .background(AppColors.controlSurface)
                        .clipShape(UnevenRoundedRectangleShape(topLeft: 22, topRight: 22))
                        .shadow(color: .black.opacity(0.18), radius: 14, y: -4)
                        .transition(.move(edge: .bottom))
                }
            }
        }
        .ignoresSafeArea()
    }

    private func card(landscape: Bool, width: CGFloat) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                LayerStackGlyph()
                    .fill(AppColors.controlActive)
                    .frame(width: 24, height: 24)
                    .accessibilityHidden(true)
                Text("Harita katmanları")
                    .font(.system(size: 22, weight: .bold))
                    .foregroundColor(AppColors.controlForeground)
                Spacer(minLength: 8)
                Button(action: onDismiss) {
                    Image(systemName: "xmark")
                        .font(.system(size: 18, weight: .medium))
                        .foregroundColor(AppColors.controlMuted)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Harita katmanlarını kapat")
            }
            .padding(.horizontal, 20)
            .padding(.top, 10)
            .padding(.bottom, landscape ? 14 : 18)

            Group {
                if landscape {
                    HStack(alignment: .top, spacing: 20) {
                        VStack(alignment: .leading, spacing: 0) {
                            sectionTitle("Harita türü")
                            sectionSubtitle("Harita görünümünü seç")
                            HStack(alignment: .top, spacing: 14) {
                                mapTypeTiles(landscape: true)
                            }
                        }
                        .frame(width: max(0, width - 81) * 0.4, alignment: .leading)

                        Rectangle()
                            .fill(AppColors.controlBorder)
                            .frame(width: 1)
                            .frame(maxHeight: .infinity)

                        VStack(alignment: .leading, spacing: 0) {
                            sectionTitle("Harita ayrıntıları")
                            sectionSubtitle("Dokunarak aç veya kapat")
                            HStack(alignment: .top, spacing: 12) {
                                detailTiles(landscape: true)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .fixedSize(horizontal: false, vertical: true)
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        sectionTitle("Harita türü")
                        sectionSubtitle("Harita görünümünü seç")
                        HStack(alignment: .top, spacing: 14) {
                            mapTypeTiles(landscape: false)
                        }

                        Rectangle()
                            .fill(AppColors.controlBorder)
                            .frame(height: 1)
                            .padding(.vertical, 20)

                        sectionTitle("Harita ayrıntıları")
                        sectionSubtitle("Dokunarak aç veya kapat")
                        HStack(alignment: .top, spacing: 12) {
                            detailTiles(landscape: false)
                        }
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, landscape ? 20 : 34)
        }
    }

    private func sectionSubtitle(_ text: LocalizedStringKey) -> some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundColor(AppColors.controlMuted)
            .padding(.top, 7)
            .padding(.bottom, 16)
    }

    @ViewBuilder
    private func mapTypeTiles(landscape: Bool) -> some View {
        LayerTile(
            label: "Varsayılan",
            selected: settingsManager.mapType == .standard,
            aspectRatio: landscape ? 1.84 : 1.42
        ) {
            DefaultMapThumbnail(dark: dark)
        } onTap: {
            settingsManager.mapType = .standard
        }

        LayerTile(
            label: "Uydu",
            selected: settingsManager.mapType == .satellite,
            aspectRatio: landscape ? 1.84 : 1.42
        ) {
            SatelliteThumbnail()
        } onTap: {
            settingsManager.mapType = .satellite
        }
    }

    @ViewBuilder
    private func detailTiles(landscape: Bool) -> some View {
        LayerTile(
            label: "Canlı trafik",
            selected: mapViewModel.isTrafficLayerEnabled,
            aspectRatio: landscape ? 1.84 : 1.42
        ) {
            TrafficThumbnail(dark: dark, on: mapViewModel.isTrafficLayerEnabled)
        } onTap: {
            mapViewModel.toggleTrafficLayer()
        }

        LayerTile(
            label: "Yükseltilmiş bina",
            selected: mapViewModel.is3DEnabled,
            aspectRatio: landscape ? 1.84 : 1.42
        ) {
            BuildingsThumbnail(dark: dark, on: mapViewModel.is3DEnabled)
        } onTap: {
            mapViewModel.setElevatedBuildings(!mapViewModel.is3DEnabled)
        }

        LayerTile(
            label: "Sokak Görünümü",
            selected: streetViewSession.isActive,
            aspectRatio: landscape ? 1.84 : 1.42
        ) {
            StreetViewThumbnail(dark: dark, on: streetViewSession.isActive)
        } onTap: {
            streetViewSession.toggle()
        }
    }

    private func sectionTitle(_ text: LocalizedStringKey) -> some View {
        Text(text)
            .font(.system(size: 19, weight: .bold))
            .foregroundColor(AppColors.controlForeground)
    }
}

/// Android referansindaki dolu katman simgesi; iki ust uste elmas.
private struct LayerStackGlyph: Shape {
    func path(in rect: CGRect) -> Path {
        func point(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
            CGPoint(x: rect.minX + rect.width * x, y: rect.minY + rect.height * y)
        }
        var path = Path()
        path.move(to: point(0.5, 0.03))
        path.addLine(to: point(0.98, 0.36))
        path.addLine(to: point(0.5, 0.69))
        path.addLine(to: point(0.02, 0.36))
        path.closeSubpath()
        path.move(to: point(0.02, 0.58))
        path.addLine(to: point(0.5, 0.9))
        path.addLine(to: point(0.98, 0.58))
        path.addLine(to: point(0.98, 0.7))
        path.addLine(to: point(0.5, 1))
        path.addLine(to: point(0.02, 0.7))
        path.closeSubpath()
        return path
    }
}

// MARK: - Katman karti

/// Tek katman karti.
///
/// Secili: 2 pt mavi kenar, kosede onay rozeti, etiket mavi ve kalin.
/// Kapali: 1 pt gri kenar, gorsel soluk, etiket gri.
private struct LayerTile<Thumbnail: View>: View {
    let label: LocalizedStringKey
    let selected: Bool
    var aspectRatio: CGFloat = 1.42
    @ViewBuilder var thumbnail: () -> Thumbnail
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(spacing: 7) {
                ZStack(alignment: .topTrailing) {
                    thumbnail()
                        .aspectRatio(aspectRatio, contentMode: .fit)
                        .frame(maxWidth: .infinity)
                        .opacity(selected ? 1 : 0.62)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .stroke(
                                    selected ? AppColors.controlActive : AppColors.controlBorder,
                                    lineWidth: selected ? 2 : 1
                                )
                        )

                    if selected {
                        Image(systemName: "checkmark")
                            .font(.system(size: 9, weight: .heavy))
                            .foregroundColor(.white)
                            .frame(width: 20, height: 20)
                            .background(AppColors.controlActive)
                            .clipShape(Circle())
                            .padding(5)
                    }
                }

                Text(label)
                    .font(.system(size: 12, weight: selected ? .bold : .semibold))
                    .foregroundColor(selected ? AppColors.controlActive : AppColors.controlMuted)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .minimumScaleFactor(0.85)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Kucuk onizlemeler
//
// Her kart kucuk bir harita parcasi: park, su, kavsak, bina. Hazir gorsel yerine
// cizim, cunku tema degisince renkler de donmeli ve her yogunluk icin ayri
// gorsel tutmak gerekmiyor.

/// Onizlemelerde kullanilan harita renkleri; gece/gunduz ayri.
private struct MiniMapColors {
    let land: Color
    let park: Color
    let water: Color
    let block: Color
    let road: Color
    let roadEdge: Color
    let building: Color
    let buildingTop: Color

    init(dark: Bool) {
        land = dark ? Color(hex: 0x1F3042) : Color(hex: 0xF1F4F8)
        park = dark ? Color(hex: 0x26402C) : Color(hex: 0xD8E9D4)
        water = dark ? Color(hex: 0x1B3850) : Color(hex: 0xBFD9EF)
        block = dark ? Color(hex: 0x28394B) : Color(hex: 0xE4EAF1)
        road = dark ? Color(hex: 0x3B5064) : Color(hex: 0xFFFFFF)
        roadEdge = dark ? Color(hex: 0x2A3B4D) : Color(hex: 0xDFE6EE)
        building = dark ? Color(hex: 0x3E556C) : Color(hex: 0xD5DEE8)
        buildingTop = dark ? Color(hex: 0x52697F) : Color(hex: 0xEDF2F7)
    }
}

/// Butun onizlemelerin ortak zemini: park, su, yapi adalari ve iki yol.
private func drawMiniMapBase(_ context: inout GraphicsContext, _ size: CGSize, _ map: MiniMapColors) {
    let w = size.width, h = size.height
    context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(map.land))

    var parkPath = Path()
    parkPath.move(to: CGPoint(x: w * 0.58, y: 0))
    parkPath.addLine(to: CGPoint(x: w, y: 0))
    parkPath.addLine(to: CGPoint(x: w, y: h * 0.42))
    parkPath.addLine(to: CGPoint(x: w * 0.72, y: h * 0.3))
    parkPath.closeSubpath()
    context.fill(parkPath, with: .color(map.park))

    var waterPath = Path()
    waterPath.move(to: CGPoint(x: 0, y: h))
    waterPath.addLine(to: CGPoint(x: 0, y: h * 0.64))
    waterPath.addCurve(
        to: CGPoint(x: w * 0.46, y: h),
        control1: CGPoint(x: w * 0.22, y: h * 0.72),
        control2: CGPoint(x: w * 0.3, y: h * 0.95)
    )
    waterPath.closeSubpath()
    context.fill(waterPath, with: .color(map.water))

    let blocks: [(CGFloat, CGFloat, CGFloat)] = [
        (0.06, 0.1, 0.2), (0.3, 0.08, 0.16), (0.62, 0.62, 0.24), (0.12, 0.36, 0.18)
    ]
    for (x, y, bw) in blocks {
        let rect = CGRect(x: w * x, y: h * y, width: w * bw, height: h * 0.2)
        context.fill(
            Path(roundedRect: rect, cornerRadius: h * 0.04),
            with: .color(map.block)
        )
    }

    let rw = h * 0.16
    func line(_ from: CGPoint, _ to: CGPoint, _ color: Color, _ width: CGFloat, round: Bool = false) {
        var p = Path()
        p.move(to: from)
        p.addLine(to: to)
        context.stroke(p, with: .color(color),
                       style: StrokeStyle(lineWidth: width, lineCap: round ? .round : .butt))
    }

    line(CGPoint(x: 0, y: h * 0.58), CGPoint(x: w, y: h * 0.58), map.roadEdge, rw * 1.3)
    line(CGPoint(x: 0, y: h * 0.58), CGPoint(x: w, y: h * 0.58), map.road, rw)
    line(CGPoint(x: w * 0.52, y: 0), CGPoint(x: w * 0.52, y: h), map.roadEdge, rw * 1.15)
    line(CGPoint(x: w * 0.52, y: 0), CGPoint(x: w * 0.52, y: h), map.road, rw * 0.85)
}

private func strokeLine(
    _ context: inout GraphicsContext,
    _ from: CGPoint, _ to: CGPoint, _ color: Color, _ width: CGFloat
) {
    var p = Path()
    p.move(to: from)
    p.addLine(to: to)
    context.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: width, lineCap: .round))
}

private struct DefaultMapThumbnail: View {
    let dark: Bool
    var body: some View {
        Canvas { context, size in
            drawMiniMapBase(&context, size, MiniMapColors(dark: dark))
        }
    }
}

private struct SatelliteThumbnail: View {
    var body: some View {
        Canvas { context, size in
            // Uydu karesi: duzensiz tarla ve agaclik lekeleri, aralarindan gecen yol.
            let w = size.width, h = size.height
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(Color(hex: 0x53613F)))

            var field = Path()
            field.move(to: .zero)
            field.addLine(to: CGPoint(x: w * 0.62, y: 0))
            field.addLine(to: CGPoint(x: w * 0.44, y: h * 0.52))
            field.addLine(to: CGPoint(x: 0, y: h * 0.38))
            field.closeSubpath()
            context.fill(field, with: .color(Color(hex: 0x6B7A4A)))

            var grove = Path()
            grove.move(to: CGPoint(x: w, y: h * 0.18))
            grove.addLine(to: CGPoint(x: w, y: h))
            grove.addLine(to: CGPoint(x: w * 0.5, y: h))
            grove.addLine(to: CGPoint(x: w * 0.66, y: h * 0.4))
            grove.closeSubpath()
            context.fill(grove, with: .color(Color(hex: 0x3E4C33)))

            context.fill(
                Path(ellipseIn: CGRect(x: w * 0.2 - h * 0.15, y: h * 0.78 - h * 0.15,
                                       width: h * 0.3, height: h * 0.3)),
                with: .color(Color(hex: 0x47583A))
            )
            context.fill(
                Path(ellipseIn: CGRect(x: w * 0.36 - h * 0.1, y: h * 0.88 - h * 0.1,
                                       width: h * 0.2, height: h * 0.2)),
                with: .color(Color(hex: 0x47583A))
            )
            context.fill(
                Path(roundedRect: CGRect(x: w * 0.52, y: h * 0.08,
                                         width: w * 0.16, height: h * 0.2),
                     cornerRadius: h * 0.03),
                with: .color(Color(hex: 0x8E8475))
            )
            strokeLine(&context, CGPoint(x: 0, y: h * 0.62), CGPoint(x: w, y: h * 0.46),
                       Color(hex: 0xB9B4A4), h * 0.1)
        }
    }
}

private struct TrafficThumbnail: View {
    let dark: Bool
    let on: Bool
    var body: some View {
        Canvas { context, size in
            drawMiniMapBase(&context, size, MiniMapColors(dark: dark))
            guard on else { return }
            // Kavsaktan gecen akis: yesilden kirmiziya.
            let w = size.width, h = size.height
            let y = h * 0.58, x = w * 0.52, lw = h * 0.09
            strokeLine(&context, CGPoint(x: 0, y: y), CGPoint(x: w * 0.34, y: y), Color(hex: 0x2E9E5B), lw)
            strokeLine(&context, CGPoint(x: w * 0.34, y: y), CGPoint(x: w * 0.58, y: y), Color(hex: 0xE0A226), lw)
            strokeLine(&context, CGPoint(x: w * 0.58, y: y), CGPoint(x: w, y: y), Color(hex: 0xC8382F), lw)
            strokeLine(&context, CGPoint(x: x, y: 0), CGPoint(x: x, y: h * 0.42), Color(hex: 0x2E9E5B), lw * 0.8)
            strokeLine(&context, CGPoint(x: x, y: h * 0.72), CGPoint(x: x, y: h), Color(hex: 0xC8382F), lw * 0.8)
        }
    }
}

private struct BuildingsThumbnail: View {
    let dark: Bool
    let on: Bool
    var body: some View {
        Canvas { context, size in
            let map = MiniMapColors(dark: dark)
            drawMiniMapBase(&context, size, map)
            guard on else { return }
            // Izometrik bloklar: on yuz koyu, ust yuz acik.
            let w = size.width, h = size.height
            func block(_ x: CGFloat, _ y: CGFloat, _ bw: CGFloat, _ bh: CGFloat) {
                let px = w * x, py = h * y, pw = w * bw, ph = h * bh
                let lift = h * 0.16
                context.fill(Path(CGRect(x: px, y: py, width: pw, height: ph)),
                             with: .color(map.building))
                var top = Path()
                top.move(to: CGPoint(x: px, y: py))
                top.addLine(to: CGPoint(x: px + pw * 0.3, y: py - lift))
                top.addLine(to: CGPoint(x: px + pw * 1.3, y: py - lift))
                top.addLine(to: CGPoint(x: px + pw, y: py))
                top.closeSubpath()
                context.fill(top, with: .color(map.buildingTop))

                var side = Path()
                side.move(to: CGPoint(x: px + pw, y: py))
                side.addLine(to: CGPoint(x: px + pw * 1.3, y: py - lift))
                side.addLine(to: CGPoint(x: px + pw * 1.3, y: py - lift + ph))
                side.addLine(to: CGPoint(x: px + pw, y: py + ph))
                side.closeSubpath()
                context.fill(side, with: .color(map.building.opacity(0.72)))
            }
            block(0.1, 0.42, 0.18, 0.2)
            block(0.6, 0.34, 0.14, 0.28)
            block(0.3, 0.66, 0.15, 0.16)
        }
    }
}

private struct StreetViewThumbnail: View {
    let dark: Bool
    let on: Bool
    var body: some View {
        Canvas { context, size in
            drawMiniMapBase(&context, size, MiniMapColors(dark: dark))
            guard on else { return }
            // Kapsamasi olan sokaklar ve uzerinde duran figur.
            let w = size.width, h = size.height
            let accent = Color(hex: 0x1D639E)
            let lw = h * 0.1
            strokeLine(&context, CGPoint(x: 0, y: h * 0.58), CGPoint(x: w, y: h * 0.58), accent, lw)
            strokeLine(&context, CGPoint(x: w * 0.52, y: 0), CGPoint(x: w * 0.52, y: h), accent, lw * 0.85)

            let cx = w * 0.52, cy = h * 0.58, r = h * 0.2
            let disc = CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2)
            context.fill(Path(ellipseIn: disc), with: .color(.white))
            context.stroke(Path(ellipseIn: disc), with: .color(accent), lineWidth: h * 0.05)

            let headR = h * 0.055
            context.fill(
                Path(ellipseIn: CGRect(x: cx - headR, y: cy - h * 0.085 - headR,
                                       width: headR * 2, height: headR * 2)),
                with: .color(accent)
            )
            context.fill(
                Path(roundedRect: CGRect(x: cx - h * 0.05, y: cy - h * 0.015,
                                         width: h * 0.1, height: h * 0.13),
                     cornerRadius: h * 0.04),
                with: .color(accent)
            )
        }
    }
}
