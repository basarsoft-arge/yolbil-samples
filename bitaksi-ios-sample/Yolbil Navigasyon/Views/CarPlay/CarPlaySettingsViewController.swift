//
//  CarPlaySettingsViewController.swift
//  Yolbil Navigasyon
//
//  CarPlay settings screen using CPListTemplate
//

import CarPlay
import Combine
import UIKit

/// CarPlay settings view controller
class CarPlaySettingsViewController: NSObject {
    
    private let settingsManager = SettingsManager.shared
    weak var interfaceController: CPInterfaceController?
    weak var mapViewModel: CarPlayMapViewModel?
    private var settingsTemplate: CPListTemplate?
    
    // Settings item identifiers
    private enum SettingType: String {
        case trafficLayer = "trafficLayer"
        case mapType = "mapType"
        case theme = "theme"
        case routeOptions = "routeOptions"
        case avoidHighways = "avoidHighways"
        case avoidTolls = "avoidTolls"
        case avoidPrivateRoads = "avoidPrivateRoads"
        case useFerry = "useFerry"
        case speedLimit = "speedLimit"
        case voiceGuidance = "voiceGuidance"
        case guidanceSoundType = "guidanceSoundType"
        case routeType = "routeType"
        case zoomProfile = "zoomProfile"
        case fixedRadar = "fixedRadar"
        case speedCorridor = "speedCorridor"
    }

    /// Radar/koridor anahtarı değişince (telefon ya da sunucu geri dönüşü) liste yenilenir.
    private var radarAlertCancellable: AnyCancellable?

    /// Sabit Radar ve Ortalama Hız Koridoru anahtarları.
    private func radarAlertItems() -> [CPListItem] {
        let preferences = RadarAlertPreferences.shared
        let on = String(localized: "Açık", bundle: LanguageChangeHelper.bundle)
        let off = String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        let radar = CPListItem(text: String(localized: "Sabit Radar Uyarısı", bundle: LanguageChangeHelper.bundle),
                               detailText: preferences.fixedRadar ? on : off)
        radar.userInfo = SettingType.fixedRadar.rawValue
        let corridor = CPListItem(text: String(localized: "Ortalama Hız Koridoru Uyarısı", bundle: LanguageChangeHelper.bundle),
                                  detailText: preferences.averageSpeedCorridor ? on : off)
        corridor.userInfo = SettingType.speedCorridor.rawValue
        return [radar, corridor]
    }

    private func observeRadarAlertPreferences() {
        let preferences = RadarAlertPreferences.shared
        radarAlertCancellable = preferences.$fixedRadar.combineLatest(preferences.$averageSpeedCorridor)
            .dropFirst()
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in self?.updateSettingsTemplate() }
    }
    
    // Theme options
    private enum ThemeOption: String {
        case light = "light"
        case dark = "dark"
        case auto = "auto"
        
        var displayName: String {
            switch self {
            // "Açık" anahtarı Açık/Kapalı anlamında çevrildiği için tema adı ayrı anahtar kullanır.
            case .light: return String(localized: "Açık (tema)", bundle: LanguageChangeHelper.bundle)
            case .dark: return String(localized: "Koyu", bundle: LanguageChangeHelper.bundle)
            case .auto: return String(localized: "Sistem", bundle: LanguageChangeHelper.bundle)
            }
        }
    }
    
    private var themeTemplate: CPListTemplate?
    private var mapTypeTemplate: CPListTemplate?
    private var routeOptionsTemplate: CPListTemplate?
    private var voiceGuidanceModeTemplate: CPListTemplate?
    private var guidanceSoundTypeTemplate: CPListTemplate?
    private var zoomProfileTemplate: CPListTemplate?

    /// Create settings template
    func createSettingsTemplate(interfaceController: CPInterfaceController, mapViewModel: CarPlayMapViewModel) -> CPListTemplate {
        self.interfaceController = interfaceController
        self.mapViewModel = mapViewModel

        var items: [CPListItem] = []

        // Araç Türü
        let currentRouteType = settingsManager.routeType
        let routeTypeDisplayName: String
        switch currentRouteType {
        case "car": routeTypeDisplayName = String(localized: "Araç", bundle: LanguageChangeHelper.bundle)
        case "truck": routeTypeDisplayName = String(localized: "Kamyon", bundle: LanguageChangeHelper.bundle)
        default: routeTypeDisplayName = String(localized: "Araç", bundle: LanguageChangeHelper.bundle)
        }
        let routeTypeItem = CPListItem(
            text: String(localized: "Araç Türü", bundle: LanguageChangeHelper.bundle),
            detailText: routeTypeDisplayName
        )
        routeTypeItem.userInfo = SettingType.routeType.rawValue
        items.append(routeTypeItem)

        // Tema
        let currentTheme = settingsManager.carPlayTheme
        let themeDisplayName = ThemeOption(rawValue: currentTheme)?.displayName ?? ThemeOption.auto.displayName
        let themeItem = CPListItem(
            text: String(localized: "Tema", bundle: LanguageChangeHelper.bundle),
            detailText: themeDisplayName
        )
        themeItem.userInfo = SettingType.theme.rawValue
        items.append(themeItem)
        
        // Trafik Katmanı
        let trafficLayerItem = CPListItem(
            text: String(localized: "Trafik Katmanı", bundle: LanguageChangeHelper.bundle),
            detailText: mapViewModel.isTrafficLayerEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        trafficLayerItem.userInfo = SettingType.trafficLayer.rawValue
        items.append(trafficLayerItem)

        // Harita Tipi
        let mapTypeItem = CPListItem(
            text: String(localized: "Harita Tipi", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.carPlayMapType.displayName
        )
        mapTypeItem.userInfo = SettingType.mapType.rawValue
        items.append(mapTypeItem)

        // Seslendirme Seçenekleri
        let voiceGuidanceItem = CPListItem(
            text: String(localized: "Seslendirme Seçenekleri", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.voiceGuidanceMode.shortLabel
        )
        voiceGuidanceItem.userInfo = SettingType.voiceGuidance.rawValue
        items.append(voiceGuidanceItem)

        // Yönlendirme Türü (telefonla aynı tercih)
        let guidanceSoundTypeItem = CPListItem(
            text: String(localized: "Yönlendirme Türü", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.guidanceSoundType.displayName
        )
        guidanceSoundTypeItem.userInfo = SettingType.guidanceSoundType.rawValue
        items.append(guidanceSoundTypeItem)

        // Yakınlık Seviyesi (Android Auto: AAZoomProfileScreen)
        let zoomProfileItem = CPListItem(
            text: String(localized: "Yakınlık Seviyesi", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.zoomProfile.displayName
        )
        zoomProfileItem.userInfo = SettingType.zoomProfile.rawValue
        items.append(zoomProfileItem)

        // Sabit Radar / Ortalama Hız Koridoru uyarıları
        items.append(contentsOf: radarAlertItems())

        // Rota Seçenekleri
        let routeOptionsItem = CPListItem(
            text: String(localized: "Rota Seçenekleri", bundle: LanguageChangeHelper.bundle),
            detailText: nil
        )
        routeOptionsItem.userInfo = SettingType.routeOptions.rawValue
        items.append(routeOptionsItem)

        let section = CPListSection(items: items)

        let template = CPListTemplate(title: String(localized: "Ayarlar", bundle: LanguageChangeHelper.bundle), sections: [section])
        template.delegate = self
        self.settingsTemplate = template
        observeRadarAlertPreferences()

        return template
    }
    
    /// Creates theme selection template
    private func createThemeSelectionTemplate() -> CPListTemplate {
        var items: [CPListItem] = []
        
        let currentTheme = settingsManager.carPlayTheme
        
        // Helper function to format theme option text with radio button indicator
        let formatThemeText = { (option: ThemeOption) -> String in
            let isSelected = currentTheme == option.rawValue
            let indicator = isSelected ? "●" : "○"
            return "\(indicator) \(option.displayName)"
        }
        
        // Light option
        let lightItem = CPListItem(
            text: formatThemeText(.light),
            detailText: nil
        )
        lightItem.userInfo = ["theme": ThemeOption.light.rawValue]
        items.append(lightItem)
        
        // Dark option
        let darkItem = CPListItem(
            text: formatThemeText(.dark),
            detailText: nil
        )
        darkItem.userInfo = ["theme": ThemeOption.dark.rawValue]
        items.append(darkItem)
        
        // Auto option
        let autoItem = CPListItem(
            text: formatThemeText(.auto),
            detailText: nil
        )
        autoItem.userInfo = ["theme": ThemeOption.auto.rawValue]
        items.append(autoItem)
        
        let section = CPListSection(items: items)
        let template = CPListTemplate(title: String(localized: "Tema", bundle: LanguageChangeHelper.bundle), sections: [section])
        template.delegate = self
        self.themeTemplate = template
        
        return template
    }
    
    /// Creates map type selection template
    private func createMapTypeSelectionTemplate() -> CPListTemplate {
        var items: [CPListItem] = []

        let currentMapType = settingsManager.carPlayMapType

        // Helper function to format map type option text with radio button indicator
        let formatMapTypeText = { (option: AppMapType) -> String in
            let isSelected = currentMapType == option
            let indicator = isSelected ? "●" : "○"
            return "\(indicator) \(option.displayName)"
        }

        // Varsayılan option
        let standardItem = CPListItem(
            text: formatMapTypeText(.standard),
            detailText: nil
        )
        standardItem.userInfo = ["mapType": AppMapType.standard.rawValue]
        items.append(standardItem)

        // Uydu option
        let satelliteItem = CPListItem(
            text: formatMapTypeText(.satellite),
            detailText: nil
        )
        satelliteItem.userInfo = ["mapType": AppMapType.satellite.rawValue]
        items.append(satelliteItem)

        let section = CPListSection(items: items)
        let template = CPListTemplate(title: String(localized: "Harita Tipi", bundle: LanguageChangeHelper.bundle), sections: [section])
        template.delegate = self
        self.mapTypeTemplate = template

        return template
    }

    /// Creates route options template
    private func createRouteOptionsTemplate() -> CPListTemplate {
        var items: [CPListItem] = []


        // Otobandan Kaçın
        let avoidHighwaysItem = CPListItem(
            text: String(localized: "Otobandan Kaçın", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.avoidHighwaysEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        avoidHighwaysItem.userInfo = SettingType.avoidHighways.rawValue
        items.append(avoidHighwaysItem)
        
        // Ücretli Yollardan Kaçın
        let avoidTollsItem = CPListItem(
            text: String(localized: "Ücretli Yollardan Kaçın", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.avoidTollsEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        avoidTollsItem.userInfo = SettingType.avoidTolls.rawValue
        items.append(avoidTollsItem)
        
        // Özel Yollardan Kaçın
        let avoidPrivateRoadsItem = CPListItem(
            text: String(localized: "Özel Yollardan Kaçın", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.avoidPrivateRoadsEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        avoidPrivateRoadsItem.userInfo = SettingType.avoidPrivateRoads.rawValue
        items.append(avoidPrivateRoadsItem)
        
        // Feribot Kullan
        let useFerryItem = CPListItem(
            text: String(localized: "Feribot Kullan", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.useFerryEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        useFerryItem.userInfo = SettingType.useFerry.rawValue
        items.append(useFerryItem)
        
        let section = CPListSection(items: items)
        let template = CPListTemplate(title: String(localized: "Rota Seçenekleri", bundle: LanguageChangeHelper.bundle), sections: [section])
        template.delegate = self
        self.routeOptionsTemplate = template
        
        return template
    }

    private func handleSettingToggle(_ settingType: SettingType) {
        switch settingType {
        case .theme:
            // Push theme selection screen
            guard let interfaceController = interfaceController else { return }
            let themeTemplate = createThemeSelectionTemplate()
            interfaceController.pushTemplate(themeTemplate, animated: true)
            
        case .routeOptions:
            // Push route options screen
            guard let interfaceController = interfaceController else { return }
            let routeOptionsTemplate = createRouteOptionsTemplate()
            interfaceController.pushTemplate(routeOptionsTemplate, animated: true)
            
        case .routeType:
            switch settingsManager.routeType {
            case "car": settingsManager.routeType = "truck"
            case "truck": settingsManager.routeType = "car"
            default: settingsManager.routeType = "car"
            }
            updateSettingsTemplate()

        case .trafficLayer:
            guard let mapViewModel = mapViewModel else {
                print("CarPlaySettingsViewController: mapViewModel is nil")
                return
            }
            mapViewModel.toggleTrafficLayer()
            updateSettingsTemplate()

        case .mapType:
            guard let interfaceController = interfaceController else { return }
            let mapTypeTemplate = createMapTypeSelectionTemplate()
            interfaceController.pushTemplate(mapTypeTemplate, animated: true)

        case .avoidHighways:
            settingsManager.avoidHighwaysEnabled.toggle()
            updateRouteOptionsTemplate()
            
        case .avoidTolls:
            settingsManager.avoidTollsEnabled.toggle()
            updateRouteOptionsTemplate()
            
        case .avoidPrivateRoads:
            settingsManager.avoidPrivateRoadsEnabled.toggle()
            updateRouteOptionsTemplate()
            
        case .useFerry:
            settingsManager.useFerryEnabled.toggle()
            updateRouteOptionsTemplate()
            
        case .speedLimit:
            settingsManager.speedLimitEnabled.toggle()
            
        case .voiceGuidance:
            guard let interfaceController = interfaceController else { return }
            let modeTemplate = createVoiceGuidanceModeTemplate()
            interfaceController.pushTemplate(modeTemplate, animated: true)

        case .guidanceSoundType:
            guard let interfaceController = interfaceController else { return }
            let typeTemplate = createGuidanceSoundTypeTemplate()
            interfaceController.pushTemplate(typeTemplate, animated: true)

        case .zoomProfile:
            guard let interfaceController = interfaceController else { return }
            let profileTemplate = createZoomProfileTemplate()
            interfaceController.pushTemplate(profileTemplate, animated: true)

        case .fixedRadar:
            let preferences = RadarAlertPreferences.shared
            preferences.set(.fixedRadar, enabled: !preferences.fixedRadar)
            updateSettingsTemplate()

        case .speedCorridor:
            let preferences = RadarAlertPreferences.shared
            preferences.set(.averageSpeedCorridor, enabled: !preferences.averageSpeedCorridor)
            updateSettingsTemplate()
        }
    }

    /// CarPlay seslendirme modu seçim ekranı (tema seçimi pattern'i).
    private func createVoiceGuidanceModeTemplate() -> CPListTemplate {
        let section = CPListSection(items: buildVoiceGuidanceModeItems())
        let template = CPListTemplate(title: String(localized: "Seslendirme Seçenekleri", bundle: LanguageChangeHelper.bundle), sections: [section])
        template.delegate = self
        self.voiceGuidanceModeTemplate = template
        return template
    }

    private func buildVoiceGuidanceModeItems() -> [CPListItem] {
        let currentMode = settingsManager.voiceGuidanceMode
        return VoiceGuidanceMode.allCases.map { mode in
            let indicator = currentMode == mode ? "●" : "○"
            let item = CPListItem(text: "\(indicator) \(mode.displayName)", detailText: nil)
            item.userInfo = ["voiceGuidanceMode": mode.rawValue]
            return item
        }
    }

    /// CarPlay yönlendirme türü (sesli / bip) seçim ekranı.
    private func createGuidanceSoundTypeTemplate() -> CPListTemplate {
        let section = CPListSection(items: buildGuidanceSoundTypeItems())
        let template = CPListTemplate(title: String(localized: "Yönlendirme Türü", bundle: LanguageChangeHelper.bundle), sections: [section])
        template.delegate = self
        self.guidanceSoundTypeTemplate = template
        return template
    }

    private func buildGuidanceSoundTypeItems() -> [CPListItem] {
        let current = settingsManager.guidanceSoundType
        return GuidanceSoundType.allCases.map { type in
            let indicator = current == type ? "●" : "○"
            let item = CPListItem(text: "\(indicator) \(type.displayName)", detailText: nil)
            item.userInfo = ["guidanceSoundType": type.rawValue]
            return item
        }
    }

    /// Navigasyon kamerası yakınlık profili seçim ekranı
    /// (Android Auto: AAZoomProfileScreen).
    private func createZoomProfileTemplate() -> CPListTemplate {
        let section = CPListSection(items: buildZoomProfileItems())
        let template = CPListTemplate(title: String(localized: "Yakınlık Seviyesi", bundle: LanguageChangeHelper.bundle), sections: [section])
        template.delegate = self
        self.zoomProfileTemplate = template
        return template
    }

    private func buildZoomProfileItems() -> [CPListItem] {
        let current = settingsManager.zoomProfile
        return NavigationZoomProfile.allCases.map { profile in
            let indicator = current == profile ? "●" : "○"
            let item = CPListItem(text: "\(indicator) \(profile.displayName)", detailText: nil)
            item.userInfo = ["zoomProfile": profile.rawValue]
            return item
        }
    }
}

// MARK: - CPListTemplateDelegate

extension CarPlaySettingsViewController: CPListTemplateDelegate {
    func listTemplate(_ listTemplate: CPListTemplate, didSelect item: CPListItem, completionHandler: @escaping () -> Void) {
        // Handle zoom profile selection
        if listTemplate === zoomProfileTemplate {
            if let userInfo = item.userInfo as? [String: String],
               let raw = userInfo["zoomProfile"],
               let profile = NavigationZoomProfile(rawValue: raw) {
                settingsManager.zoomProfile = profile
                listTemplate.updateSections([CPListSection(items: buildZoomProfileItems())])

                // Seçim navigasyon sürerken de anında uygulansın.
                mapViewModel?.applyNavigationCamera()

                interfaceController?.popTemplate(animated: true)
                updateSettingsTemplate()
            }
            completionHandler()
            return
        }

        // Handle guidance sound type selection
        if listTemplate === guidanceSoundTypeTemplate {
            if let userInfo = item.userInfo as? [String: String],
               let typeRaw = userInfo["guidanceSoundType"],
               let type = GuidanceSoundType(rawValue: typeRaw) {
                settingsManager.guidanceSoundType = type
                listTemplate.updateSections([CPListSection(items: buildGuidanceSoundTypeItems())])
                // Bip seçildiğinde sürücü yeni yönlendirme sesini araç hoparlöründen hemen duyar.
                if type.isBeep {
                    GuidanceBeep.shared.playPreview()
                }

                interfaceController?.popTemplate(animated: true)
                updateSettingsTemplate()
            }
            completionHandler()
            return
        }

        // Handle voice guidance mode selection
        if listTemplate === voiceGuidanceModeTemplate {
            if let userInfo = item.userInfo as? [String: String],
               let modeRaw = userInfo["voiceGuidanceMode"],
               let mode = VoiceGuidanceMode(rawValue: modeRaw) {
                settingsManager.voiceGuidanceMode = mode
                listTemplate.updateSections([CPListSection(items: buildVoiceGuidanceModeItems())])

                interfaceController?.popTemplate(animated: true)
                updateSettingsTemplate()
            }
            completionHandler()
            return
        }

        // Check if this is map type selection template
        if listTemplate === mapTypeTemplate {
            // Handle map type selection
            if let userInfo = item.userInfo as? [String: String],
               let mapTypeValue = userInfo["mapType"],
               let mapTypeOption = AppMapType(rawValue: mapTypeValue) {
                settingsManager.carPlayMapType = mapTypeOption

                // Update map type selection template to show selected state
                var items: [CPListItem] = []
                let currentMapType = settingsManager.carPlayMapType

                // Helper function to format map type option text with radio button indicator
                let formatMapTypeText = { (option: AppMapType) -> String in
                    let isSelected = currentMapType == option
                    let indicator = isSelected ? "●" : "○"
                    return "\(indicator) \(option.displayName)"
                }

                let standardItem = CPListItem(
                    text: formatMapTypeText(.standard),
                    detailText: nil
                )
                standardItem.userInfo = ["mapType": AppMapType.standard.rawValue]
                items.append(standardItem)

                let satelliteItem = CPListItem(
                    text: formatMapTypeText(.satellite),
                    detailText: nil
                )
                satelliteItem.userInfo = ["mapType": AppMapType.satellite.rawValue]
                items.append(satelliteItem)

                let section = CPListSection(items: items)
                listTemplate.updateSections([section])

                // Pop back to settings
                interfaceController?.popTemplate(animated: true)

                // Update settings template to show new map type
                updateSettingsTemplate()
            }
            completionHandler()
            return
        }

        // Check if this is theme selection template
        if listTemplate === themeTemplate {
            // Handle theme selection
            if let userInfo = item.userInfo as? [String: String],
               let themeValue = userInfo["theme"],
               let themeOption = ThemeOption(rawValue: themeValue) {
                settingsManager.carPlayTheme = themeValue
                
                // Update theme selection template to show selected state
                var items: [CPListItem] = []
                let currentTheme = settingsManager.carPlayTheme
                
                // Helper function to format theme option text with radio button indicator
                let formatThemeText = { (option: ThemeOption) -> String in
                    let isSelected = currentTheme == option.rawValue
                    let indicator = isSelected ? "●" : "○"
                    return "\(indicator) \(option.displayName)"
                }
                
                let lightItem = CPListItem(
                    text: formatThemeText(.light),
                    detailText: nil
                )
                lightItem.userInfo = ["theme": ThemeOption.light.rawValue]
                items.append(lightItem)
                
                let darkItem = CPListItem(
                    text: formatThemeText(.dark),
                    detailText: nil
                )
                darkItem.userInfo = ["theme": ThemeOption.dark.rawValue]
                items.append(darkItem)
                
                let autoItem = CPListItem(
                    text: formatThemeText(.auto),
                    detailText: nil
                )
                autoItem.userInfo = ["theme": ThemeOption.auto.rawValue]
                items.append(autoItem)
                
                let section = CPListSection(items: items)
                listTemplate.updateSections([section])
                
                // Pop back to settings
                interfaceController?.popTemplate(animated: true)
                
                // Update settings template to show new theme
                updateSettingsTemplate()
            }
            completionHandler()
            return
        }
        
        // Handle regular settings
        guard let settingTypeString = item.userInfo as? String,
              let settingType = SettingType(rawValue: settingTypeString) else {
            completionHandler()
            return
        }
        
        // If we're in route options template, handle toggle directly
        if listTemplate === routeOptionsTemplate {
            handleSettingToggle(settingType)
            completionHandler()
            return
        }
        
        handleSettingToggle(settingType)
        completionHandler()
    }
    
    /// Updates route options template to reflect current settings
    private func updateRouteOptionsTemplate() {
        guard let routeOptionsTemplate = routeOptionsTemplate else { return }

        var items: [CPListItem] = []


        // Otobandan Kaçın
        let avoidHighwaysItem = CPListItem(
            text: String(localized: "Otobandan Kaçın", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.avoidHighwaysEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        avoidHighwaysItem.userInfo = SettingType.avoidHighways.rawValue
        items.append(avoidHighwaysItem)
        
        // Ücretli Yollardan Kaçın
        let avoidTollsItem = CPListItem(
            text: String(localized: "Ücretli Yollardan Kaçın", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.avoidTollsEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        avoidTollsItem.userInfo = SettingType.avoidTolls.rawValue
        items.append(avoidTollsItem)
        
        // Özel Yollardan Kaçın
        let avoidPrivateRoadsItem = CPListItem(
            text: String(localized: "Özel Yollardan Kaçın", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.avoidPrivateRoadsEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        avoidPrivateRoadsItem.userInfo = SettingType.avoidPrivateRoads.rawValue
        items.append(avoidPrivateRoadsItem)
        
        // Feribot Kullan
        let useFerryItem = CPListItem(
            text: String(localized: "Feribot Kullan", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.useFerryEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        )
        useFerryItem.userInfo = SettingType.useFerry.rawValue
        items.append(useFerryItem)
        
        let section = CPListSection(items: items)
        routeOptionsTemplate.updateSections([section])
    }
    
    /// Updates settings template to reflect current theme
    private func updateSettingsTemplate() {
        guard let settingsTemplate = settingsTemplate else { return }

        var items: [CPListItem] = []

        // Araç Türü
        let currentRouteType = settingsManager.routeType
        let routeTypeDisplayName: String
        switch currentRouteType {
        case "car": routeTypeDisplayName = String(localized: "Araç", bundle: LanguageChangeHelper.bundle)
        case "truck": routeTypeDisplayName = String(localized: "Kamyon", bundle: LanguageChangeHelper.bundle)
        default: routeTypeDisplayName = String(localized: "Araç", bundle: LanguageChangeHelper.bundle)
        }
        let routeTypeItem = CPListItem(
            text: String(localized: "Araç Türü", bundle: LanguageChangeHelper.bundle),
            detailText: routeTypeDisplayName
        )
        routeTypeItem.userInfo = SettingType.routeType.rawValue
        items.append(routeTypeItem)

        // Tema
        let currentTheme = settingsManager.carPlayTheme
        let themeDisplayName = ThemeOption(rawValue: currentTheme)?.displayName ?? ThemeOption.auto.displayName
        let themeItem = CPListItem(
            text: String(localized: "Tema", bundle: LanguageChangeHelper.bundle),
            detailText: themeDisplayName
        )
        themeItem.userInfo = SettingType.theme.rawValue
        items.append(themeItem)
        
        // Trafik Katmanı
        if let mapViewModel = mapViewModel {
            let trafficLayerItem = CPListItem(
                text: String(localized: "Trafik Katmanı", bundle: LanguageChangeHelper.bundle),
                detailText: mapViewModel.isTrafficLayerEnabled ? String(localized: "Açık", bundle: LanguageChangeHelper.bundle) : String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
            )
            trafficLayerItem.userInfo = SettingType.trafficLayer.rawValue
            items.append(trafficLayerItem)
        }

        // Harita Tipi
        let mapTypeItem = CPListItem(
            text: String(localized: "Harita Tipi", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.carPlayMapType.displayName
        )
        mapTypeItem.userInfo = SettingType.mapType.rawValue
        items.append(mapTypeItem)

        // Seslendirme Seçenekleri
        let voiceGuidanceItem = CPListItem(
            text: String(localized: "Seslendirme Seçenekleri", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.voiceGuidanceMode.shortLabel
        )
        voiceGuidanceItem.userInfo = SettingType.voiceGuidance.rawValue
        items.append(voiceGuidanceItem)

        // Yönlendirme Türü (telefonla aynı tercih)
        let guidanceSoundTypeItem = CPListItem(
            text: String(localized: "Yönlendirme Türü", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.guidanceSoundType.displayName
        )
        guidanceSoundTypeItem.userInfo = SettingType.guidanceSoundType.rawValue
        items.append(guidanceSoundTypeItem)

        // Yakınlık Seviyesi
        let zoomProfileItem = CPListItem(
            text: String(localized: "Yakınlık Seviyesi", bundle: LanguageChangeHelper.bundle),
            detailText: settingsManager.zoomProfile.displayName
        )
        zoomProfileItem.userInfo = SettingType.zoomProfile.rawValue
        items.append(zoomProfileItem)

        // Sabit Radar / Ortalama Hız Koridoru uyarıları
        items.append(contentsOf: radarAlertItems())

        // Rota Seçenekleri
        let routeOptionsItem = CPListItem(
            text: String(localized: "Rota Seçenekleri", bundle: LanguageChangeHelper.bundle),
            detailText: nil
        )
        routeOptionsItem.userInfo = SettingType.routeOptions.rawValue
        items.append(routeOptionsItem)

        let section = CPListSection(items: items)
        settingsTemplate.updateSections([section])
    }
}
