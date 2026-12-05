import SwiftUI
import UIKit

struct MapPoiDetailDialog: View {
    @ObservedObject var controller: MapPoiDetailController
    let onRoute: (Double, Double, String) -> Void
    let onMessage: (String) -> Void

    @State private var expandedPhoto: Int?
    @State private var entrance: CGFloat = 0
    @State private var detailsHeight: CGFloat = 0

    var body: some View {
        if let state = controller.state {
            GeometryReader { proxy in
                let size = proxy.size
                let wide = size.width > size.height && size.width >= 600
                ZStack {
                    Color.black.opacity(0.6)
                        .ignoresSafeArea()
                        .onTapGesture { controller.dismiss() }
                    card(state: state, wide: wide, size: size)
                    if let initial = expandedPhoto, !photos(state).isEmpty {
                        expandedGallery(state: state, initial: initial, size: size)
                    }
                }
                .frame(width: size.width, height: size.height)
            }
            .onAppear { animateEntrance() }
            .onChange(of: state.selection.id) { _ in
                expandedPhoto = nil
                animateEntrance()
            }
        }
    }

    private func animateEntrance() {
        entrance = 0
        withAnimation(.easeOut(duration: 0.24)) { entrance = 1 }
    }

    private func photos(_ state: MapPoiDetailState) -> [String] {
        state.poi?.photoUrls ?? []
    }

    private func displayName(_ state: MapPoiDetailState) -> String {
        if let adi = state.poi?.adi?.nonBlank { return adi }
        if let name = state.selection.name.nonBlank { return name }
        return String(localized: "Konum bilgisi", bundle: LanguageChangeHelper.bundle)
    }

    private func routeTarget(_ state: MapPoiDetailState) -> (Double, Double)? {
        guard let longitude = state.poi?.lon ?? state.selection.longitude,
              let latitude = state.poi?.lat ?? state.selection.latitude,
              longitude.isFinite, latitude.isFinite,
              (-180.0...180.0).contains(longitude), (-90.0...90.0).contains(latitude),
              longitude != 0 || latitude != 0 else { return nil }
        return (longitude, latitude)
    }

    private func card(state: MapPoiDetailState, wide: Bool, size: CGSize) -> some View {
        let outerPadding: CGFloat = wide ? 16 : 20
        let maxHeight = size.height * (wide ? 0.9 : 0.88)
        let name = displayName(state)
        return Group {
            if wide {
                HStack(spacing: 0) {
                    PoiPhotoGallery(
                        photos: photos(state), name: name, loading: state.loading,
                        onExpand: { expandedPhoto = $0 }
                    )
                    .frame(width: (min(size.width - outerPadding * 2, 920)) * 0.43)
                    .frame(maxHeight: .infinity)
                    details(state: state, name: name, wide: true, maxHeight: size.height * 0.82)
                        .frame(maxHeight: .infinity, alignment: .top)
                }
                .frame(height: size.height * 0.82)
            } else {
                details(state: state, name: name, wide: false, maxHeight: maxHeight)
            }
        }
        .frame(maxWidth: wide ? 920 : 560)
        .background(AppColors.neutral50)
        .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
        .shadow(color: .black.opacity(0.25), radius: 20, x: 0, y: 8)
        .frame(maxHeight: maxHeight)
        .padding(outerPadding)
        .opacity(entrance)
        .scaleEffect(0.96 + 0.04 * entrance)
        .offset(y: (1 - entrance) * 20)
    }

    private func details(state: MapPoiDetailState, name: String, wide: Bool, maxHeight: CGFloat) -> some View {
        let routeTarget = routeTarget(state)
        let scrollMaxHeight = max(0, maxHeight - 81)
        return VStack(spacing: 0) {
            ScrollView {
                VStack(spacing: 0) {
                    if !wide {
                        PoiPhotoGallery(
                            photos: photos(state), name: name, loading: state.loading,
                            onExpand: { expandedPhoto = $0 },
                            onClose: { controller.dismiss() }
                        )
                        .frame(height: 210)
                    }
                    HStack(alignment: .top, spacing: 0) {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(state.poi?.kategori?.nonBlank
                                 ?? String(localized: "Konum bilgisi", bundle: LanguageChangeHelper.bundle))
                                .font(.system(size: 14, weight: .medium))
                                .foregroundColor(AppColors.controlAccent)
                            Text(name)
                                .font(.system(size: 24, weight: .bold))
                                .foregroundColor(AppColors.neutral900)
                                .fixedSize(horizontal: false, vertical: true)
                            if let ustKategori = state.poi?.ustKategori?.nonBlank,
                               ustKategori != state.poi?.kategori {
                                Text(ustKategori)
                                    .font(.system(size: 12))
                                    .foregroundColor(AppColors.neutral500)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if wide {
                            Button { controller.dismiss() } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 18, weight: .medium))
                                    .foregroundColor(AppColors.neutral800)
                                    .frame(width: 48, height: 48)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(Text("Kapat"))
                        }
                    }
                    .padding(.leading, 22)
                    .padding(.trailing, 12)
                    .padding(.top, 20)
                    PoiInformation(state: state, retry: { controller.retry() }, onMessage: onMessage)
                }
                .background(
                    GeometryReader { geometry in
                        Color.clear.preference(key: PoiDetailsHeightKey.self, value: geometry.size.height)
                    }
                )
            }
            .frame(height: detailsHeight > 0 ? min(detailsHeight, scrollMaxHeight) : nil)
            .onPreferenceChange(PoiDetailsHeightKey.self) { detailsHeight = $0 }

            Divider().background(AppColors.neutral300.opacity(0.5))

            Button {
                if let routeTarget {
                    onRoute(routeTarget.0, routeTarget.1, name)
                }
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: "arrow.triangle.turn.up.right.diamond.fill")
                    Text("Rota oluştur")
                        .font(.system(size: 14, weight: .bold))
                }
                .foregroundColor(routeTarget == nil ? AppColors.neutral400 : .white)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(routeTarget == nil ? AppColors.neutral200 : AppColors.primary500)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(routeTarget == nil)
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
        }
    }

    private func expandedGallery(state: MapPoiDetailState, initial: Int, size: CGSize) -> some View {
        ZStack {
            Color.black.opacity(0.6)
                .ignoresSafeArea()
                .onTapGesture { expandedPhoto = nil }
            PoiPhotoGallery(
                photos: photos(state), name: displayName(state), loading: false,
                initialPage: initial, fullImage: true,
                onClose: { expandedPhoto = nil }
            )
            .background(Color(red: 0x10 / 255, green: 0x18 / 255, blue: 0x20 / 255))
            .frame(height: size.height * 0.9)
            .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        }
    }
}

private struct PoiDetailsHeightKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

private struct PoiPhotoGallery: View {
    let photos: [String]
    let name: String
    let loading: Bool
    var initialPage: Int = 0
    var fullImage: Bool = false
    var onExpand: ((Int) -> Void)?
    var onClose: (() -> Void)?

    @State private var page: Int

    init(
        photos: [String], name: String, loading: Bool,
        initialPage: Int = 0, fullImage: Bool = false,
        onExpand: ((Int) -> Void)? = nil, onClose: (() -> Void)? = nil
    ) {
        self.photos = photos
        self.name = name
        self.loading = loading
        self.initialPage = initialPage
        self.fullImage = fullImage
        self.onExpand = onExpand
        self.onClose = onClose
        _page = State(initialValue: min(max(initialPage, 0), max(photos.count - 1, 0)))
    }

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [AppColors.primary100, AppColors.neutral200],
                startPoint: .topLeading, endPoint: .bottomTrailing
            )
            if photos.isEmpty {
                VStack(spacing: 12) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.system(size: 30))
                        .foregroundColor(AppColors.controlAccent)
                        .frame(width: 36, height: 36)
                        .padding(18)
                        .background(Circle().fill(AppColors.neutral50.opacity(0.65)))
                    if loading {
                        ProgressView()
                    } else {
                        Text("Fotoğraf bulunmuyor")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundColor(AppColors.neutral500)
                    }
                }
                .padding(24)
            } else {
                TabView(selection: $page) {
                    ForEach(Array(photos.enumerated()), id: \.offset) { index, url in
                        PoiPhoto(url: url, fullImage: fullImage, onTap: onExpand.map { expand in { expand(index) } })
                            .accessibilityLabel(Text("\(name), fotoğraf \(index + 1)"))
                            .tag(index)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))

                VStack {
                    Spacer()
                    LinearGradient(colors: [.clear, .black.opacity(0.48)], startPoint: .top, endPoint: .bottom)
                        .frame(height: 65)
                }
                .allowsHitTesting(false)

                HStack(spacing: 7) {
                    Image(systemName: "photo.on.rectangle")
                        .font(.system(size: 13))
                    Text(verbatim: "\(page + 1) / \(photos.count)")
                        .font(.system(size: 12, weight: .medium))
                }
                .foregroundColor(.white)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(Color.black.opacity(0.48))
                .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                .padding(14)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                .allowsHitTesting(false)

                if photos.count > 1 {
                    HStack(spacing: 5) {
                        ForEach(0..<min(photos.count, 7), id: \.self) { index in
                            let selected = index == min(page, 6)
                            Capsule()
                                .fill(Color.white.opacity(selected ? 1 : 0.45))
                                .frame(width: selected ? 18 : 5, height: 5)
                        }
                    }
                    .padding(20)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                    .allowsHitTesting(false)
                }
            }

            if let onExpand, !photos.isEmpty {
                overlayButton(systemName: "arrow.up.left.and.arrow.down.right", label: "Fotoğrafı büyüt") {
                    onExpand(page)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            }
            if let onClose {
                overlayButton(systemName: "xmark", label: "Kapat", action: onClose)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
            }
        }
        .clipped()
    }

    private func overlayButton(systemName: String, label: LocalizedStringKey, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 18, weight: .semibold))
                .foregroundColor(.white)
                .frame(width: 48, height: 48)
                .background(Circle().fill(Color.black.opacity(0.42)))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(label))
        .padding(10)
    }
}

private struct PoiPhoto: View {
    let url: String
    let fullImage: Bool
    let onTap: (() -> Void)?

    @State private var attempt = 0

    var body: some View {
        AsyncImage(url: MapPoiUri.url(url), transaction: Transaction(animation: .easeInOut(duration: 0.2))) { phase in
            switch phase {
            case .success(let image):
                if fullImage {
                    ZoomablePoiImage(image: image)
                } else {
                    Color.clear.overlay(image.resizable().scaledToFill()).clipped()
                        .contentShape(Rectangle())
                        .onTapGesture { onTap?() }
                }
            case .failure:
                VStack(spacing: 4) {
                    Image(systemName: "photo.badge.exclamationmark")
                        .foregroundColor(AppColors.neutral500)
                    Text("Fotoğraf yüklenemedi")
                        .font(.system(size: 12))
                        .foregroundColor(AppColors.neutral500)
                    Button("Yeniden dene") { attempt += 1 }
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(AppColors.controlAccent)
                }
                .padding(20)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(AppColors.neutral200)
            default:
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .id(attempt)
    }
}

private struct ZoomablePoiImage: View {
    let image: Image

    @State private var scale: CGFloat = 1
    @State private var lastScale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero

    private let maxScale: CGFloat = 4
    private let doubleTapScale: CGFloat = 2.5

    var body: some View {
        GeometryReader { geometry in
            let size = geometry.size
            image.resizable().scaledToFit()
                .frame(width: size.width, height: size.height)
                .scaleEffect(scale)
                .offset(offset)
                .contentShape(Rectangle())
                .onTapGesture(count: 2) {
                    withAnimation(.easeInOut(duration: 0.25)) {
                        if scale > 1 {
                            reset()
                        } else {
                            scale = doubleTapScale
                            lastScale = doubleTapScale
                        }
                    }
                }
                .gesture(
                    MagnificationGesture()
                        .onChanged { value in
                            scale = min(max(lastScale * value, 1), maxScale)
                            offset = clamped(offset, in: size)
                        }
                        .onEnded { _ in
                            if scale <= 1 {
                                withAnimation(.easeInOut(duration: 0.2)) { reset() }
                            } else {
                                lastScale = scale
                                offset = clamped(offset, in: size)
                                lastOffset = offset
                            }
                        }
                )
                .highPriorityGesture(
                    DragGesture()
                        .onChanged { value in
                            offset = clamped(
                                CGSize(
                                    width: lastOffset.width + value.translation.width,
                                    height: lastOffset.height + value.translation.height
                                ),
                                in: size
                            )
                        }
                        .onEnded { _ in lastOffset = offset },
                    including: scale > 1 ? .all : .subviews
                )
        }
        .clipped()
        .onDisappear { reset() }
    }

    private func clamped(_ value: CGSize, in size: CGSize) -> CGSize {
        let maxX = size.width * (scale - 1) / 2
        let maxY = size.height * (scale - 1) / 2
        return CGSize(
            width: min(max(value.width, -maxX), maxX),
            height: min(max(value.height, -maxY), maxY)
        )
    }

    private func reset() {
        scale = 1
        lastScale = 1
        offset = .zero
        lastOffset = .zero
    }
}

private struct PoiInformation: View {
    let state: MapPoiDetailState
    let retry: () -> Void
    let onMessage: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            if state.loading {
                IndeterminateLinearProgress()
                Text("Konum detayları getiriliyor…")
                    .font(.system(size: 14))
                    .foregroundColor(AppColors.neutral500)
            } else if state.error {
                Text("Detaylar alınamadı. Bağlantınızı kontrol edip yeniden deneyebilirsiniz.")
                    .font(.system(size: 14))
                    .foregroundColor(AppColors.neutral500)
                    .fixedSize(horizontal: false, vertical: true)
                Button(action: retry) {
                    Text("Yeniden dene")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(AppColors.primary900)
                        .padding(.horizontal, 24)
                        .frame(height: 40)
                        .background(Capsule().fill(AppColors.primary100))
                }
                .buttonStyle(.plain)
            } else if let poi = state.poi {
                poiDetails(poi)
            }
        }
        .padding(22)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func poiDetails(_ poi: MapPoiDetail) -> some View {
        let address = poiAddress(poi)
        if !address.isEmpty {
            HStack(spacing: 0) {
                Image(systemName: "mappin.circle.fill")
                    .font(.system(size: 20))
                    .foregroundColor(AppColors.controlAccent)
                    .frame(width: 22, height: 22)
                Spacer().frame(width: 12)
                PoiDetailField(label: "Adres", value: address)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Button {
                    UIPasteboard.general.string = address
                    onMessage(String(localized: "Adres kopyalandı", bundle: LanguageChangeHelper.bundle))
                } label: {
                    Image(systemName: "doc.on.doc")
                        .font(.system(size: 17))
                        .foregroundColor(AppColors.controlAccent)
                        .frame(width: 48, height: 48)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Adresi kopyala"))
            }
            .padding(.leading, 14)
            .padding(.vertical, 14)
            .padding(.trailing, 4)
            .background(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .fill(AppColors.neutral200.opacity(0.45))
            )
        }
        if let phone = poi.telefon?.nonBlank {
            outlinedButton(systemName: "phone.fill", title: Text(verbatim: phone)) {
                let encoded = phone.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? phone
                open(URL(string: "tel:\(encoded)"))
            }
        }
        if let web = poi.web?.trimmingCharacters(in: .whitespacesAndNewlines).nonBlank {
            let uri = web.contains("://") ? web : "https://\(web)"
            if let scheme = MapPoiUri.scheme(uri)?.lowercased(), ["http", "https"].contains(scheme) {
                outlinedButton(systemName: "globe", title: Text("Web sitesi")) {
                    open(MapPoiUri.url(uri))
                }
            }
        }
        if let email = poi.email?.nonBlank {
            PoiDetailField(label: "E-posta", value: email)
        }
        if address.isEmpty, poi.telefon?.nonBlank == nil, poi.web?.nonBlank == nil, poi.email?.nonBlank == nil {
            Text("Bu konum için ek iletişim bilgisi bulunmuyor.")
                .font(.system(size: 12))
                .foregroundColor(AppColors.neutral500)
        }
    }

    private func poiAddress(_ poi: MapPoiDetail) -> String {
        var parts: [String] = []
        for part in [poi.mahalle, poi.csbm, poi.ilce, poi.il] {
            if let value = part?.nonBlank, !parts.contains(value) {
                parts.append(value)
            }
        }
        return parts.joined(separator: ", ")
    }

    private func outlinedButton(systemName: String, title: Text, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                Image(systemName: systemName)
                    .font(.system(size: 15))
                title
                    .font(.system(size: 14, weight: .medium))
            }
            .foregroundColor(AppColors.controlAccent)
            .frame(maxWidth: .infinity, minHeight: 48)
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .stroke(AppColors.neutral400, lineWidth: 1)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func open(_ url: URL?) {
        guard let url else {
            onMessage(String(localized: "Bu işlem için uygun uygulama bulunamadı", bundle: LanguageChangeHelper.bundle))
            return
        }
        UIApplication.shared.open(url) { success in
            if !success {
                onMessage(String(localized: "Bu işlem için uygun uygulama bulunamadı", bundle: LanguageChangeHelper.bundle))
            }
        }
    }
}

private struct PoiDetailField: View {
    let label: LocalizedStringKey
    let value: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.system(size: 12, weight: .medium))
                .foregroundColor(AppColors.neutral500)
            Text(value)
                .font(.system(size: 14))
                .foregroundColor(AppColors.neutral900)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

private struct IndeterminateLinearProgress: View {
    @State private var animate = false

    var body: some View {
        GeometryReader { geometry in
            ZStack(alignment: .leading) {
                Capsule().fill(AppColors.primary100)
                Capsule()
                    .fill(AppColors.primary500)
                    .frame(width: geometry.size.width * 0.35)
                    .offset(x: animate ? geometry.size.width : -geometry.size.width * 0.35)
            }
            .clipped()
        }
        .frame(height: 4)
        .onAppear {
            withAnimation(.linear(duration: 1.2).repeatForever(autoreverses: false)) {
                animate = true
            }
        }
    }
}

private extension String {
    var nonBlank: String? {
        trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : self
    }
}
