import SwiftUI

/// Hız limiti tabelasının tema değişiminden etkilenmeyen dış halkası.
private let speedLimitRingColor = Color(red: 0xE5 / 255, green: 0x39 / 255, blue: 0x35 / 255)

struct SpeedDisplayView: View {
    let currentSpeedKmh: Int
    let speedLimitKmh: Int  // 0 = veri yok
    var compact: Bool = false

    private var isOverSpeed: Bool {
        guard speedLimitKmh > 0 else { return false }
        return currentSpeedKmh > speedLimitKmh
    }

    var body: some View {
        HStack(spacing: 0) {
            CurrentSpeedView(speed: currentSpeedKmh, isWarning: isOverSpeed,
                             compact: compact)
            if speedLimitKmh > 0 {
                Spacer().frame(width: 10)
                SpeedLimitSignView(limit: speedLimitKmh, compact: compact)
            }
        }
    }
}

// Klasik Avrupa tarzı hız limiti tabelası
struct SpeedLimitSignView: View {
    let limit: Int
    var compact: Bool = false

    var body: some View {
        ZStack {
            // Dış kırmızı halka
            Circle()
                .fill(speedLimitRingColor)
                .frame(width: compact ? 48 : 60, height: compact ? 48 : 60)

            // İç beyaz daire
            Circle()
                .fill(Color.white)
                .frame(width: compact ? 36 : 48, height: compact ? 36 : 48)

            // Hız limiti değeri
            Text("\(limit)")
                .font(.system(size: limit >= 100 ? 20 : 24, weight: .heavy))
                .foregroundColor(Color(hex: 0x111111))
        }
        .shadow(color: .black.opacity(0.18), radius: 3, y: 2)
    }
}

// Anlık hız göstergesi
struct CurrentSpeedView: View {
    let speed: Int
    let isWarning: Bool
    var compact: Bool = false

    @Environment(\.colorScheme) private var colorScheme

    private var speedColor: Color {
        isWarning ? (colorScheme == .dark ? Color(hex: 0xFF453A) : Color(hex: 0xFF3B30)) :
            (colorScheme == .dark ? .white : Color(hex: 0x1C1C1E))
    }

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 4) {
            Text(speed >= 0 ? "\(speed)" : "--")
                .font(.system(size: compact ? 24 : 32, weight: .bold))
                .foregroundColor(speedColor)

            Text("km/h")
                .font(.system(size: 13))
                .foregroundColor(.secondary)
                .padding(.top, 10)
        }
        .padding(.horizontal, compact ? 8 : 14)
        .frame(minWidth: compact ? 80 : 92)
        .frame(height: compact ? 48 : 60)
        .background(colorScheme == .dark ? Color.black : Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14)
            .strokeBorder(isWarning ? speedColor : AppColors.controlBorder,
                          lineWidth: isWarning ? 2 : 0.5))
    }
}

struct CurrentSpeedPill: View {
    let speed: Int
    let speedLimitKmh: Int
    var compact: Bool = false
    /// Rota tipine göre ikon (Android: car -> ic_car, truck -> ic_truck, pedestrian -> person).
    var routeType: RouteRequest.RouteType = .car

    private var vehicleIconName: String {
        switch routeType {
        case .car: return "ic_car"
        case .truck: return "ic_truck"
        case .pedestrian: return "person"
        }
    }

    private var isOverSpeed: Bool {
        guard speedLimitKmh > 0 else { return false }
        return speed > speedLimitKmh
    }

    private var accentColor: Color {
        isOverSpeed ? AppColors.controlCloseForeground : AppColors.controlForeground
    }

    var body: some View {
        HStack(spacing: compact ? 5 : 8) {
            Image(vehicleIconName)
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .frame(width: compact ? 22 : 26, height: compact ? 18 : 22)
                .foregroundColor(accentColor)

            Text("\(speed >= 0 ? "\(speed)" : "--") km")
                .font(.system(size: compact ? 13 : 16, weight: .bold))
                .foregroundColor(accentColor)
        }
        .padding(.horizontal, compact ? 10 : 14)
        .padding(.vertical, compact ? 7 : 10)
        .background(
            RoundedRectangle(cornerRadius: 14)
                .fill(AppColors.controlSurface)
                .overlay(
                    RoundedRectangle(cornerRadius: 14)
                        .stroke(isOverSpeed ? accentColor : AppColors.controlBorder, lineWidth: 1)
                )
        )
    }
}

struct StandaloneSpeedLimitSign: View {
    let limit: Int
    var compact: Bool = false

    var body: some View {
        ZStack {
            Circle()
                .fill(speedLimitRingColor)
                .frame(width: compact ? 46 : 60, height: compact ? 46 : 60)
            Circle()
                .fill(Color.white)
                .frame(width: compact ? 37 : 48, height: compact ? 37 : 48)
            Text("\(limit)")
                .font(.system(size: compact ? 19 : 25, weight: .bold))
                .foregroundColor(.black)
        }
    }
}

#Preview {
    VStack(spacing: 20) {
        SpeedDisplayView(currentSpeedKmh: 50, speedLimitKmh: 60)
        SpeedDisplayView(currentSpeedKmh: 70, speedLimitKmh: 60)
        SpeedDisplayView(currentSpeedKmh: 80, speedLimitKmh: 0)

        CurrentSpeedPill(speed: 65, speedLimitKmh: 50)
        StandaloneSpeedLimitSign(limit: 50)
    }
    .padding()
    .background(Color.gray.opacity(0.3))
}
