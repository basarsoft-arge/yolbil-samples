//
//  SettingsView.swift
//  Yolbil Navigasyon
//
//  App settings view
//

import SwiftUI
import UIKit
import AVFoundation

struct SettingsView: View {
    @ObservedObject private var settingsManager = SettingsManager.shared
    @ObservedObject private var radarAlertPreferences = RadarAlertPreferences.shared
    @State private var showRadarAlertSaveFailure = false
    @ObservedObject var mapViewModel: PhoneMapViewModel
    @Environment(\.dismiss) var dismiss
    @State private var selectedRouteType: String = SettingsManager.shared.routeType
    @State private var selectedTheme: String = SettingsManager.shared.carPlayTheme
    @State private var selectedIconType: Int = IconPrefs.get()
    @State private var selectedCustomModelId: String? = IconPrefs.getCustomModelId()
    @State private var developerMaxSnapMeters: Double = SettingsManager.shared.developerMaxSnapDistanceMeters
    @State private var isMeasurementToolsExpanded = false
    @State private var isFuelSettingsExpanded = false
    @State private var isRoutePreferencesExpanded = false
    @State private var selectedFuelType: Int = SettingsManager.shared.fuelType
    @State private var selectedSoundMode: SoundMode = SettingsManager.shared.soundMode
    @State private var isSoundSettingsExpanded = false
    @State private var ttsVoices: [AVSpeechSynthesisVoice] = []
    @State private var selectedTtsVoiceIdentifier: String = SettingsManager.shared.ttsVoiceIdentifier
    @State private var ttsVolume: Float = SettingsManager.shared.ttsVolume
    @State private var ttsRate: Float = SettingsManager.shared.ttsRate
    @State private var consumptionText: String = SettingsView.consumptionString(SettingsManager.shared.averageFuelConsumption)
    @State private var versionTapCount = 0
    @State private var videoTapCount = 0
    @AppStorage(SettingsManager.maneuverInfoPositionKey) private var maneuverInfoPosition = SettingsManager.defaultManeuverInfoPosition

    var body: some View {
        NavigationView {
            List {
                Section {
                    routeTypeSection
                } header: {
                    Text("Navigasyon")
                }

                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Tema")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(.secondary)

                        HStack(spacing: 10) {
                            themeCard(title: "Sistem", assetName: "theme_system_preview", value: "auto")
                            // "Açık" anahtarı Açık/Kapalı anlamında çevrildiği için tema adı ayrı anahtar kullanır.
                            themeCard(title: "Açık (tema)", assetName: "theme_light_preview", value: "light")
                            themeCard(title: "Koyu", assetName: "theme_dark_preview", value: "dark")
                        }
                    }

                    vehicleSelectorCard
                } header: {
                    Text("Harita")
                }

                if mapViewModel.developerModeEnabled && !mapViewModel.developerVideoMode {
                    Section {
                        ForEach(PoiVisibilityType.allCases) { poiType in
                            Toggle(
                                poiType.displayName,
                                isOn: Binding(
                                    get: { settingsManager.isPoiVisible(poiType) },
                                    set: { settingsManager.setPoiVisibility($0, for: poiType) }
                                )
                            )
                        }
                    } header: {
                        Text("POI Görünürlüğü")
                    }
                }

                Section {
                    NavigationLink(
                        destination: FavoritesSheetView(
                            viewModel: FavoritesViewModel(),
                            mapViewModel: mapViewModel,
                            onSelect: { result in
                                mapViewModel.selectSearchResult(result)
                                dismiss()
                            },
                            onEdit: { kind, favorite in
                                mapViewModel.startFavoritePicking(kind: kind, editing: favorite)
                                dismiss()
                            }
                        )
                    ) {
                        HStack {
                            Image(systemName: "bookmark.fill")
                                .foregroundColor(.orange)
                                .frame(width: 24)
                            Text("Favori Konumlar")
                        }
                    }

                    fuelSettingsDropdown
                    routePreferencesDropdown
                    soundSettingsCard
                } header: {
                    Text("Navigasyon")
                }

                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        Button {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                isMeasurementToolsExpanded.toggle()
                            }
                        } label: {
                            HStack {
                                Text("Ölçüm Araçları")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundColor(.secondary)
                                Spacer()
                                Image(systemName: isMeasurementToolsExpanded ? "chevron.up" : "chevron.down")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundColor(.secondary)
                            }
                        }
                        .buttonStyle(.plain)

                        if isMeasurementToolsExpanded {
                            HStack(spacing: 10) {
                                measurementCard(
                                    title: "Mesafe Hesapla",
                                    assetName: "measure_distance_icon",
                                    isSelected: settingsManager.distanceToolEnabled
                                ) {
                                    mapViewModel.beginMeasurement(.distance)
                                    dismiss()
                                }

                                measurementCard(
                                    title: "Alan Hesapla",
                                    assetName: "measure_area_icon",
                                    isSelected: settingsManager.areaToolEnabled
                                ) {
                                    mapViewModel.beginMeasurement(.area)
                                    dismiss()
                                }
                            }
                        }
                    }
                } header: {
                    Text("Harita Araçları")
                }

                // Section {
                //     NavigationLink(destination: LogView()) {
                //         HStack {
                //             Image(systemName: "doc.text.magnifyingglass")
                //                 .foregroundColor(.blue)
                //             Text("Saha Testi Logları")
                //         }
                //     }
                // } header: {
                //     Text("Hata / Log")
                // }

                Section {
                    appLanguageCard
                }

                Section {
                    HStack {
                        Spacer()
                        Text("v\(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "2.0.27")")
                            .font(.footnote)
                            .foregroundColor(.gray)
                            .contentShape(Rectangle())
                            .onTapGesture {
                                versionTapCount += 1
                                if versionTapCount >= 5 {
                                    versionTapCount = 0
                                    videoTapCount = 0
                                    mapViewModel.toggleDeveloperMode()
                                    
                                    // Titreşim bildirimi (Haptic feedback)
                                    let generator = UIImpactFeedbackGenerator(style: .medium)
                                    generator.impactOccurred()
                                }
                            }
                        Spacer()
                    }
                    .listRowBackground(Color.clear)
                    // Ortalanmış metinlerde ayırıcı metnin başından çizilip kaymış görünüyor.
                    .listRowSeparator(.hidden)
                    if mapViewModel.developerModeEnabled {
                        HStack {
                            Spacer()
                            Text("Geliştirici modu açık" + (mapViewModel.developerVideoMode ? " · Video" : ""))
                                .font(.footnote)
                                .foregroundColor(.red)
                                .contentShape(Rectangle())
                                .onTapGesture {
                                    videoTapCount += 1
                                    if videoTapCount >= 5 {
                                        videoTapCount = 0
                                        mapViewModel.toggleDeveloperVideoMode()
                                    }
                                }
                            Spacer()
                        }
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                    }
                }
            }
            // Dil bu ekranda değiştiği için başlık her çizimde seçili dilden çözülür;
            // anahtar sabit kaldığında gezinme çubuğu başlığı kendiliğinden yenilenmiyor.
            .navigationTitle(String(localized: "Ayarlar", bundle: LanguageChangeHelper.bundle))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Kapat") {
                        dismiss()
                    }
                }
            }
        }
        .preferredColorScheme(resolvedColorScheme)
        .onAppear {
            selectedTheme = settingsManager.carPlayTheme
            selectedRouteType = settingsManager.routeType
            selectedFuelType = settingsManager.fuelType
            consumptionText = SettingsView.consumptionString(settingsManager.averageFuelConsumption)
            selectedSoundMode = settingsManager.soundMode
            selectedTtsVoiceIdentifier = settingsManager.ttsVoiceIdentifier
            ttsVolume = settingsManager.ttsVolume
            ttsRate = settingsManager.ttsRate
            if selectedSoundMode.isSystemTts {
                loadTtsVoices()
            }
        }
        // dropFirst: ekran açılırken eski bir hata yeniden gösterilmez.
        .onReceive(radarAlertPreferences.$saveFailureId.dropFirst().compactMap { $0 }) { failureId in
            withAnimation { showRadarAlertSaveFailure = true }
            DispatchQueue.main.asyncAfter(deadline: .now() + 3) {
                guard radarAlertPreferences.saveFailureId == failureId else { return }
                withAnimation { showRadarAlertSaveFailure = false }
            }
        }
    }

    private static func consumptionString(_ value: Double) -> String {
        value > 0 ? String(value) : ""
    }

    private func themeCard(title: LocalizedStringKey, assetName: String, value: String) -> some View {
        let isSelected = selectedTheme == value

        return Button {
            selectedTheme = value
            mapViewModel.changeTheme(value)
        } label: {
            VStack(spacing: 6) {
                Image(assetName)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
                    .frame(maxWidth: .infinity)
                    .frame(height: 52)
                    .clipShape(RoundedRectangle(cornerRadius: 10))

                Text(title)
                    .font(.system(size: 12, weight: isSelected ? .semibold : .regular))
                    .foregroundColor(.primary)
                    .lineLimit(1)
            }
            .padding(6)
            .frame(maxWidth: .infinity)
            .background(Color(.secondarySystemBackground))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(isSelected ? Color.blue : Color.clear, lineWidth: 2)
            )
            .clipShape(RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
    }

    // MARK: - Araç türü seçin

    private var vehicleSelectorCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Araç türü seçin")
                .font(.system(size: 14, weight: .bold))
                .foregroundColor(.primary)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    defaultVehicleOptionCard(type: IconPrefs.typeCar, assetName: "blue_dot_car", label: "Araba")
                    defaultVehicleOptionCard(type: IconPrefs.typeTruck, assetName: "blue_dot_truck", label: "Kamyon")
                    defaultVehicleOptionCard(type: IconPrefs.typeWalk, assetName: "blue_dot_walk", label: "Mavi ok")

                    if !mapViewModel.downloadedVehicleModels.isEmpty {
                        ForEach(mapViewModel.downloadedVehicleModels) { model in
                            vehicleOptionCard(
                                label: Text(verbatim: model.displayName),
                                assetName: vehicleIconResForModel(model.id),
                                isSelected: selectedIconType == IconPrefs.typeCustom && selectedCustomModelId == model.id
                            ) {
                                selectedIconType = IconPrefs.typeCustom
                                selectedCustomModelId = model.id
                                IconPrefs.setCustomModel(modelId: model.id, filePath: model.filePath, scale: model.scale)
                            }
                        }
                    } else {
                        downloadVehicleCard
                    }
                }
                .padding(.horizontal, 4)
            }
        }
        .onAppear {
            mapViewModel.refreshDownloadedVehicleModels()
        }
    }

    private func defaultVehicleOptionCard(type: Int, assetName: String, label: LocalizedStringKey) -> some View {
        vehicleOptionCard(
            label: Text(label),
            assetName: assetName,
            isSelected: selectedIconType == type && type != IconPrefs.typeCustom
        ) {
            selectedIconType = type
            selectedCustomModelId = nil
            IconPrefs.set(type)
        }
    }

    private func vehicleIconResForModel(_ modelId: String) -> String {
        switch modelId.lowercased() {
        case "bus": return "bus_model"
        case "black_car": return "black_car"
        case "motorcycle": return "motorcycle"
        case "truck_green": return "truck_green"
        case "sedan": return "sedan"
        default: return "blue_dot_car"
        }
    }

    private func vehicleCardImageArea<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        ZStack {
            Image("theme_light_preview")
                .resizable()
                .aspectRatio(contentMode: .fill)
                .frame(width: 132, height: 132 / 2.5)
            content()
        }
        .frame(width: 132, height: 132 / 2.5)
        .clipShape(RoundedRectangle(cornerRadius: 10))
    }

    private func vehicleOptionCard(label: Text, assetName: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 8) {
                vehicleCardImageArea {
                    Image(assetName)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                        .frame(width: 60, height: 60)
                }

                label
                    .font(.system(size: 13, weight: isSelected ? .bold : .regular))
                    .foregroundColor(isSelected ? AppColors.primaryBlue : .primary)
                    .multilineTextAlignment(.center)
                    .padding(.bottom, 8)
            }
            .frame(width: 132)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .strokeBorder(isSelected ? AppColors.primaryBlue : Color.clear, lineWidth: 2)
            )
            .contentShape(RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
    }

    private var downloadVehicleCard: some View {
        let downloadState = mapViewModel.vehicleDownloadState
        let isLoading = downloadState == .inProgress
        let isError: Bool
        if case .error = downloadState {
            isError = true
        } else {
            isError = false
        }
        let isCompleted = downloadState == .success
        let borderColor: Color = isCompleted ? AppColors.primaryBlue : (isError ? AppColors.materialError : .clear)
        let textColor: Color = isCompleted ? AppColors.primaryBlue : (isError ? AppColors.materialError : .primary)
        let buttonLabel: LocalizedStringKey = isLoading ? "Araç indiriliyor…" : (isError ? "Tekrar dene" : "Daha fazla araç")

        return Button {
            mapViewModel.downloadVehicleAssets()
        } label: {
            VStack(spacing: 8) {
                vehicleCardImageArea {
                    if isLoading {
                        ProgressView()
                    } else if isCompleted {
                        Image("check")
                            .renderingMode(.template)
                            .resizable()
                            .aspectRatio(contentMode: .fit)
                            .foregroundColor(AppColors.primaryBlue)
                            .frame(width: 32, height: 32)
                    } else {
                        Image("cars")
                            .resizable()
                            .aspectRatio(contentMode: .fit)
                            .frame(width: 92, height: 92)
                    }
                }

                Text(buttonLabel)
                    .font(.system(size: 13, weight: isCompleted ? .bold : .regular))
                    .foregroundColor(textColor)
                    .multilineTextAlignment(.center)
                    .padding(.bottom, 8)
            }
            .frame(width: 132)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .strokeBorder(borderColor, lineWidth: 2)
            )
            .contentShape(RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
        .allowsHitTesting(!isLoading)
    }

    private var routeTypeSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Image(systemName: "car.fill")
                    .foregroundColor(.blue)
                    .frame(width: 24)
                Text("Ulaşım Türü")
                    .foregroundColor(.primary)
                Spacer()
                Picker("", selection: $selectedRouteType) {
                    Text("Araç").tag("car")
                    Text("Yaya").tag("pedestrian")
                    Text("Kamyon").tag("truck")
                }
                .pickerStyle(.menu)
                .labelsHidden()
            }
            .onChange(of: selectedRouteType) { newValue in
                settingsManager.routeType = newValue
            }
        }
    }

    // MARK: - Uygulama Dili (Android AppLanguageCard parity)

    private var appLanguageCard: some View {
        let languageChangeHelper = LanguageChangeHelper()
        let availableLanguages = languageChangeHelper.allLanguages
        let currentCode = settingsManager.systemLanguage
        let safeCurrentLanguage = availableLanguages.first { $0.code == currentCode } ?? availableLanguages[0]

        return HStack {
            Text("Uygulama Dili")
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(.secondary)
            Spacer()
            Menu {
                Picker("", selection: Binding(
                    get: { safeCurrentLanguage.code },
                    set: { onCurrentLanguageChange($0) }
                )) {
                    ForEach(availableLanguages, id: \.code) { language in
                        Text(language.name).tag(language.code)
                    }
                }
            } label: {
                HStack(spacing: 4) {
                    Text(safeCurrentLanguage.name)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                }
                .font(.system(size: 13, weight: .semibold))
            }
        }
    }

    private func onCurrentLanguageChange(_ newLanguage: String) {
        guard newLanguage != settingsManager.systemLanguage else { return }
        settingsManager.systemLanguage = newLanguage
        LanguageChangeHelper().changeLanguage(newLanguage)
        // SDK metinleri de yeni dile geçer.
        LocalizationManager.shared.setLanguage(newLanguage)
    }

    private var fuelSettingsDropdown: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) {
                    isFuelSettingsExpanded.toggle()
                }
            } label: {
                HStack {
                    Image(systemName: "fuelpump.fill")
                        .foregroundColor(.orange)
                        .frame(width: 24)
                    Text("Yakıt Ayarları")
                        .foregroundColor(.primary)
                    Spacer()
                    Image(systemName: isFuelSettingsExpanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(.secondary)
                }
            }
            .buttonStyle(.plain)

            if isFuelSettingsExpanded {
                VStack(alignment: .leading, spacing: 8) {
                    Picker("Araç Yakıt Tipi", selection: $selectedFuelType) {
                        ForEach(FuelType.allCases) { fuel in
                            Text(fuel.displayName).tag(fuel.rawValue)
                        }
                    }
                    .onChange(of: selectedFuelType) { newValue in
                        settingsManager.fuelType = newValue
                    }
                    Divider()

                    HStack {
                        Text("Ortalama Tüketim")
                        Spacer()
                        TextField("Örn: 7.5", text: $consumptionText)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(maxWidth: 80)
                            .onChange(of: consumptionText) { newValue in
                                let normalized = newValue.replacingOccurrences(of: ",", with: ".")
                                if normalized.isEmpty {
                                    settingsManager.averageFuelConsumption = 0
                                } else if let parsed = Double(normalized) {
                                    settingsManager.averageFuelConsumption = parsed
                                }
                            }
                        Text("L/100km")
                            .foregroundColor(.secondary)
                            .font(.callout)
                    }
                }
                .padding(.leading, 32)
                .padding(.top, 2)
            }
        }
    }

    // MARK: - Ses Ayarları (Android SoundSettingsCard parity)

    private var soundSettingsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) {
                    isSoundSettingsExpanded.toggle()
                }
            } label: {
                HStack {
                    Image(systemName: "speaker.wave.2.fill")
                        .foregroundColor(.blue)
                        .frame(width: 24)
                    Text("Ses Ayarları")
                        .foregroundColor(.primary)
                    Spacer()
                    Image(systemName: isSoundSettingsExpanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(.secondary)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if isSoundSettingsExpanded {
                Text("Seslendirme Modu")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(.secondary)
                    .padding(.horizontal, 4)
                    .padding(.top, 2)

                VStack(spacing: 8) {
                    ForEach(VoiceGuidanceMode.allCases) { mode in
                        voiceGuidanceModeRow(mode)
                    }
                }
                .padding(.horizontal, 4)

                Text("Yönlendirme Türü")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(.secondary)
                    .padding(.horizontal, 4)
                    .padding(.top, 6)

                HStack(spacing: 12) {
                    ForEach(GuidanceSoundType.allCases) { type in
                        guidanceSoundTypeChip(type)
                    }
                }
                .padding(.horizontal, 4)

                Text("Ses Kaynağı")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(.secondary)
                    .padding(.horizontal, 4)
                    .padding(.top, 6)

                HStack(spacing: 12) {
                    ForEach(SoundMode.allCases) { mode in
                        soundModeChip(mode)
                    }
                }
                .padding(.horizontal, 4)

                if selectedSoundMode.isSystemTts {
                    ttsVoiceSelector
                }
            }
        }
    }

    private func voiceGuidanceModeRow(_ mode: VoiceGuidanceMode) -> some View {
        let isSelected = settingsManager.voiceGuidanceMode == mode

        return Button {
            settingsManager.voiceGuidanceMode = mode
        } label: {
            Text(mode.displayName)
                .font(.system(size: 13, weight: isSelected ? .bold : .regular))
                .foregroundColor(isSelected ? AppColors.primaryBlue : .primary)
                .lineLimit(1)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
                .background(
                    RoundedRectangle(cornerRadius: 12)
                        .fill(isSelected ? AppColors.selectedOptionBackground : Color.clear)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 12)
                        .stroke(
                            isSelected ? AppColors.primaryBlue : Color(.systemGray3).opacity(0.5),
                            lineWidth: 1.5
                        )
                )
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func guidanceSoundTypeChip(_ type: GuidanceSoundType) -> some View {
        let isSelected = settingsManager.guidanceSoundType == type

        return Button {
            settingsManager.guidanceSoundType = type
            // Bip seçildiğinde kullanıcı yeni yönlendirme sesini hemen duyar.
            if type.isBeep {
                GuidanceBeep.shared.playPreview()
            }
        } label: {
            Text(type.displayName)
                .font(.system(size: 12, weight: isSelected ? .bold : .regular))
                .foregroundColor(isSelected ? AppColors.primaryBlue : .primary)
                .lineLimit(1)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
                .background(
                    RoundedRectangle(cornerRadius: 12)
                        .fill(isSelected ? AppColors.selectedOptionBackground : Color.clear)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 12)
                        .stroke(
                            isSelected ? AppColors.primaryBlue : Color(.systemGray3).opacity(0.5),
                            lineWidth: 1.5
                        )
                )
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func soundModeChip(_ mode: SoundMode) -> some View {
        let isSelected = selectedSoundMode == mode

        return Button {
            selectSoundMode(mode)
        } label: {
            Text(mode.displayName)
                .font(.system(size: 12, weight: isSelected ? .bold : .regular))
                .foregroundColor(isSelected ? AppColors.primaryBlue : .primary)
                .lineLimit(1)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
                .background(
                    RoundedRectangle(cornerRadius: 12)
                        .fill(isSelected ? AppColors.selectedOptionBackground : Color.clear)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 12)
                        .stroke(
                            isSelected ? AppColors.primaryBlue : Color(.systemGray3).opacity(0.5),
                            lineWidth: 1.5
                        )
                )
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var ttsVoiceSelector: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("TTS sesi")
                .font(.system(size: 12, weight: .semibold))
                .foregroundColor(.primary)
                .padding(.bottom, 4)

            if ttsVoices.isEmpty {
                Text("Cihazda kullanılabilir TTS sesi bulunamadı.")
                    .font(.system(size: 12))
                    .foregroundColor(.secondary)
            } else {
                VStack(spacing: 6) {
                    ForEach(ttsVoices, id: \.identifier) { voice in
                        ttsVoiceRow(voice)
                    }
                }
            }

            if ttsVoices.count < 2 {
                Text("Türkçe için sistemde tek ses yüklü. Ayarlar › Erişilebilirlik › Sözlü İçerik › Sesler › Türkçe bölümünden ek ses indirebilirsiniz.")
                    .font(.system(size: 11))
                    .foregroundColor(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 6)
            }

            Text("Komut ses seviyesi")
                .font(.system(size: 12, weight: .semibold))
                .foregroundColor(.primary)
                .padding(.top, 10)
                .padding(.leading, 2)

            Slider(value: $ttsVolume, in: 0.2...1.0, step: 0.2)
                .tint(AppColors.primary500)
                .padding(.horizontal, 4)
                .onChange(of: ttsVolume) { newValue in
                    settingsManager.ttsVolume = newValue
                }

            Text("\(Int(ttsVolume * 100))%")
                .font(.system(size: 11))
                .foregroundColor(.primary.opacity(0.8))
                .frame(maxWidth: .infinity, alignment: .trailing)
                .padding(.trailing, 8)
                .padding(.top, 2)

            Text("Konuşma hızı")
                .font(.system(size: 12, weight: .semibold))
                .foregroundColor(.primary)
                .padding(.top, 10)
                .padding(.leading, 2)

            Slider(value: $ttsRate, in: 0.5...1.5, step: 0.2)
                .tint(AppColors.primary500)
                .padding(.horizontal, 4)
                .onChange(of: ttsRate) { newValue in
                    settingsManager.ttsRate = newValue
                }

            Text(String(format: "%.1fx", ttsRate))
                .font(.system(size: 11))
                .foregroundColor(.primary.opacity(0.8))
                .frame(maxWidth: .infinity, alignment: .trailing)
                .padding(.trailing, 8)
                .padding(.top, 2)
        }
        .padding(.top, 4)
    }

    private func ttsVoiceRow(_ voice: AVSpeechSynthesisVoice) -> some View {
        let isSelected = selectedTtsVoiceIdentifier == voice.identifier

        return Button {
            selectTtsVoice(voice)
        } label: {
            HStack(spacing: 8) {
                Circle()
                    .fill(isSelected ? AppColors.primaryBlue : Color(.systemGray3).opacity(0.6))
                    .frame(width: 12, height: 12)
                Text(SettingsView.voiceLabel(voice))
                    .font(.system(size: 12))
                    .foregroundColor(isSelected ? AppColors.primaryBlue : .primary)
                    .lineLimit(1)
                Spacer()
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(
                RoundedRectangle(cornerRadius: 10)
                    .fill(isSelected ? AppColors.selectedOptionBackground : Color.clear)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10)
                    .stroke(
                        isSelected ? AppColors.primaryBlue : Color(.systemGray3).opacity(0.6),
                        lineWidth: 1
                    )
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    /// iOS bir dil için tek ses adı verir; ayırt edici olan kalite varyantıdır.
    private static func voiceLabel(_ voice: AVSpeechSynthesisVoice) -> String {
        if #available(iOS 16.0, *), voice.quality == .premium {
            return "\(voice.name) · Premium"
        }
        if voice.quality == .enhanced {
            return String(localized: "\(voice.name) · Gelişmiş", bundle: LanguageChangeHelper.bundle)
        }
        return voice.name
    }

    private func selectSoundMode(_ mode: SoundMode) {
        guard selectedSoundMode != mode else { return }
        selectedSoundMode = mode
        settingsManager.soundMode = mode

        if mode.isSystemTts {
            loadTtsVoices()
        }
    }

    private func selectTtsVoice(_ voice: AVSpeechSynthesisVoice) {
        selectedTtsVoiceIdentifier = voice.identifier
        settingsManager.ttsVoiceIdentifier = voice.identifier
        // Android ile aynı: ses seçilince örnek cümle çalınır.
        // Bip ile yönlendirme seçiliyken ses denemesi çift bip olarak çalar.
        if settingsManager.guidanceSoundType.isBeep {
            GuidanceBeep.shared.playPreview()
        } else {
            VoiceGuidanceManager.shared.previewSelectedVoice()
        }
    }

    private func loadTtsVoices() {
        let voices = VoiceGuidanceManager.shared.availableNavigationVoices()
        ttsVoices = voices

        guard !voices.contains(where: { $0.identifier == selectedTtsVoiceIdentifier }),
              let firstVoice = voices.first else { return }

        selectedTtsVoiceIdentifier = firstVoice.identifier
        settingsManager.ttsVoiceIdentifier = firstVoice.identifier
    }

    private var routePreferencesDropdown: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) {
                    isRoutePreferencesExpanded.toggle()
                }
            } label: {
                HStack {
                    Image(systemName: "arrow.triangle.branch")
                        .foregroundColor(.purple)
                        .frame(width: 24)
                    Text("Rota Tercihleri")
                        .foregroundColor(.primary)
                    Spacer()
                    Image(systemName: isRoutePreferencesExpanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(.secondary)
                }
            }
            .buttonStyle(.plain)

            if isRoutePreferencesExpanded {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Text("Otobandan Kaçın")
                            .foregroundColor(.primary)
                        Spacer()
                        Toggle("Otobandan Kaçın", isOn: Binding(
                            get: { settingsManager.avoidHighwaysEnabled },
                            set: { settingsManager.avoidHighwaysEnabled = $0 }
                        ))
                        .labelsHidden()
                    }
                    Divider()

                    HStack {
                        Text("Ücretli Yollardan Kaçın")
                            .foregroundColor(.primary)
                        Spacer()
                        Toggle("Ücretli Yollardan Kaçın", isOn: Binding(
                            get: { settingsManager.avoidTollsEnabled },
                            set: { settingsManager.avoidTollsEnabled = $0 }
                        ))
                        .labelsHidden()
                    }
                    Divider()

                    HStack {
                        Text("Özel Yollardan Kaçın")
                            .foregroundColor(.primary)
                        Spacer()
                        Toggle("Özel Yollardan Kaçın", isOn: Binding(
                            get: { settingsManager.avoidPrivateRoadsEnabled },
                            set: { settingsManager.avoidPrivateRoadsEnabled = $0 }
                        ))
                        .labelsHidden()
                    }
                    Divider()

                    HStack {
                        Text("Feribot Kullan")
                            .foregroundColor(.primary)
                        Spacer()
                        Toggle("Feribot Kullan", isOn: Binding(
                            get: { settingsManager.useFerryEnabled },
                            set: { settingsManager.useFerryEnabled = $0 }
                        ))
                        .labelsHidden()
                    }
                    Divider()

                    BosphorusCrossingsSection()
                    Divider()

                    HStack {
                        Text("Uyarı Levhalarını Göster")
                            .foregroundColor(.primary)
                        Spacer()
                        Toggle("Uyarı Levhalarını Göster", isOn: Binding(
                            get: { settingsManager.roadSignCardEnabled },
                            set: { settingsManager.roadSignCardEnabled = $0 }
                        ))
                        .labelsHidden()
                    }
                    Divider()

                    if mapViewModel.developerModeEnabled && !mapViewModel.developerVideoMode {
                        // Video modunda geliştirici ayarlarını gizle.
                        HStack {
                            Text("Manevra Oklarını Göster")
                                .foregroundColor(.primary)
                            Spacer()
                            Toggle("Manevra Oklarını Göster", isOn: Binding(
                                get: { settingsManager.maneuverArrowsEnabled },
                                set: { settingsManager.maneuverArrowsEnabled = $0 }
                            ))
                            .labelsHidden()
                        }
                        Divider()

                        HStack {
                            Text("Manevra Popup'larını Göster")
                                .foregroundColor(.primary)
                            Spacer()
                            Toggle("Manevra Popup'larını Göster", isOn: Binding(
                                get: { settingsManager.maneuverPopupsEnabled },
                                set: { settingsManager.maneuverPopupsEnabled = $0 }
                            ))
                            .labelsHidden()
                        }
                        Divider()

                    }

                    HStack {
                        Text("Yol Uyarılarını Rotada Göster")
                            .foregroundColor(.primary)
                        Spacer()
                        Toggle("Yol Uyarılarını Rotada Göster", isOn: Binding(
                            get: { settingsManager.driverAlertsOnRouteEnabled },
                            set: { settingsManager.driverAlertsOnRouteEnabled = $0 }
                        ))
                        .labelsHidden()
                    }
                    Divider()

                    if mapViewModel.developerModeEnabled && !mapViewModel.developerVideoMode {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Max Snap Mesafesi: \(Int(developerMaxSnapMeters)) m")
                                .foregroundColor(AppColors.controlAccent)
                            Slider(
                                value: $developerMaxSnapMeters,
                                in: 5...100,
                                step: 5
                            ) { isEditing in
                                if !isEditing {
                                    settingsManager.developerMaxSnapDistanceMeters = Double(developerMaxSnapMeters)
                                }
                            }
                        }
                        Divider()

                        HStack {
                            Text("Route Progress Kalan Süre ve Mesafe (Deneysel)")
                                .foregroundColor(.primary)
                            Spacer()
                            Toggle("Route Progress Kalan Süre ve Mesafe (Deneysel)", isOn: Binding(
                                get: { settingsManager.routeProgressRemainingInfoEnabled },
                                set: { settingsManager.routeProgressRemainingInfoEnabled = $0 }
                            ))
                            .labelsHidden()
                        }
                        Divider()
                    }

                    HStack {
                        Text("Hız Limitini Göster")
                            .foregroundColor(.primary)
                        Spacer()
                        Toggle("Hız Limitini Göster", isOn: Binding(
                            get: { settingsManager.speedLimitEnabled },
                            set: { settingsManager.speedLimitEnabled = $0 }
                        ))
                        .labelsHidden()
                    }
                    Divider()

                    HStack {
                        Text("Yönlendirme Oku ve Mesafe Konumu")
                            .foregroundColor(.primary)
                        Spacer()
                        Picker("", selection: $maneuverInfoPosition) {
                            Text("Sol").tag("left")
                            Text("Sağ").tag("right")
                        }
                        .pickerStyle(.menu)
                        .labelsHidden()
                    }

                    speedEnforcementToggles
                }
                .padding(.leading, 32)
                .padding(.top, 2)
            }
        }
    }

    /// Android SpeedEnforcementSettingsCard: her anahtar kendi türünü (ses, ekran uyarısı, harita) kapatır.
    @ViewBuilder
    private var speedEnforcementToggles: some View {
        Divider()
        HStack {
            Text("Sabit Radar Uyarısı")
                .foregroundColor(.primary)
            Spacer()
            Toggle("Sabit Radar Uyarısı", isOn: Binding(
                get: { radarAlertPreferences.fixedRadar },
                set: { radarAlertPreferences.set(.fixedRadar, enabled: $0) }
            ))
            .labelsHidden()
        }
        Divider()
        HStack {
            Text("Ortalama Hız Koridoru Uyarısı")
                .foregroundColor(.primary)
            Spacer()
            Toggle("Ortalama Hız Koridoru Uyarısı", isOn: Binding(
                get: { radarAlertPreferences.averageSpeedCorridor },
                set: { radarAlertPreferences.set(.averageSpeedCorridor, enabled: $0) }
            ))
            .labelsHidden()
        }
        if showRadarAlertSaveFailure {
            Text("Ayar kaydedilemedi, önceki değere dönüldü.")
                .font(.footnote)
                .foregroundColor(.red)
                .transition(.opacity)
        }
    }

    private func measurementCard(title: LocalizedStringKey, assetName: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(assetName)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
                    .frame(maxWidth: .infinity)
                    .frame(height: 52)
                    .clipShape(RoundedRectangle(cornerRadius: 10))

                Text(title)
                    .font(.system(size: 12, weight: isSelected ? .semibold : .regular))
                    .foregroundColor(.primary)
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
            }
            .padding(6)
            .frame(maxWidth: .infinity)
            .background(Color(.secondarySystemBackground))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(isSelected ? Color.blue : Color.clear, lineWidth: 2)
            )
            .clipShape(RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
    }
    
    private var resolvedColorScheme: ColorScheme? {
        switch selectedTheme {
        case "light":
            return .light
        case "dark":
            return .dark
        default:
            return currentSystemColorScheme
        }
    }

    private var currentSystemColorScheme: ColorScheme {
        UIScreen.main.traitCollection.userInterfaceStyle == .dark ? .dark : .light
    }
}

#Preview {
    SettingsView(mapViewModel: PhoneMapViewModel())
}
