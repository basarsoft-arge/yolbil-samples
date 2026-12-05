//
//  BosphorusCrossingsSection.swift
//  Yolbil Navigasyon
//
//  İstanbul Boğaz geçiş tercihleri - Android IstanbulCrossingsAccordion karşılığı.
//  Kamyon modunda 15 Temmuz, FSM ve Avrasya kullanılamaz (açık ve kilitli), YSS kullanılır
//  (kapalı ve kilitli); Osmangazi serbest kalır. Kayıtlı tercihler kamyon modunda değişmez.
//

import SwiftUI

struct BosphorusCrossingsSection: View {
    @ObservedObject private var settings = SettingsManager.shared
    @State private var isExpanded = false

    private var truckMode: Bool { settings.routeType == "truck" }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) {
                    isExpanded.toggle()
                }
            } label: {
                HStack {
                    Text("Ek ayarlar")
                        .foregroundColor(.primary)
                    Spacer()
                    Image(systemName: isExpanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(.secondary)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if isExpanded {
                if truckMode {
                    Text("Kamyon modunda Boğaz köprüsü geçişi Yavuz Sultan Selim üzerinden yapılır. 15 Temmuz, FSM ve Avrasya kullanılamaz.")
                        .font(.footnote)
                        .foregroundColor(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }

                crossingRow("15 Temmuz Şehitler Köprüsü’nü kullanma",
                            isOn: lockedBinding(\.avoidJuly15MartyrsBridge, truckValue: true))
                crossingRow("Fatih Sultan Mehmet Köprüsü’nü kullanma",
                            isOn: lockedBinding(\.avoidFatihSultanMehmetBridge, truckValue: true))
                crossingRow("Yavuz Sultan Selim Köprüsü’nü kullanma",
                            isOn: lockedBinding(\.avoidYavuzSultanSelimBridge, truckValue: false))
                crossingRow("Osmangazi Köprüsü’nü kullanma",
                            isOn: lockedBinding(\.avoidOsmangaziBridge, truckValue: nil))
                crossingRow("Avrasya Tüneli’ni kullanma",
                            isOn: lockedBinding(\.avoidEurasiaTunnel, truckValue: true))
            }
        }
    }

    /// `truckValue` nil değilse kamyon modunda geçiş o değerde kilitlenir.
    private func lockedBinding(
        _ keyPath: ReferenceWritableKeyPath<SettingsManager, Bool>,
        truckValue: Bool?
    ) -> (binding: Binding<Bool>, locked: Bool) {
        let locked = truckMode && truckValue != nil
        let binding = Binding<Bool>(
            get: { locked ? (truckValue ?? false) : settings[keyPath: keyPath] },
            set: { newValue in
                guard !locked else { return }
                settings[keyPath: keyPath] = newValue
            }
        )
        return (binding, locked)
    }

    private func crossingRow(_ title: LocalizedStringKey, isOn: (binding: Binding<Bool>, locked: Bool)) -> some View {
        HStack {
            Text(title)
                .foregroundColor(.primary)
            Spacer()
            Toggle(title, isOn: isOn.binding)
                .labelsHidden()
        }
        .padding(.leading, 12)
        .disabled(isOn.locked)
        .opacity(isOn.locked ? 0.55 : 1)
    }
}
