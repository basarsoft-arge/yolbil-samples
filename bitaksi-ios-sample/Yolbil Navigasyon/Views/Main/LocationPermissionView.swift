//
//  LocationPermissionView.swift
//  Yolbil Navigasyon
//
//  Konum izni verilmemiş durumda gösterilen ekran.
//

import SwiftUI
import CoreLocation

struct LocationPermissionView: View {
    @ObservedObject var locationManager: LocationManager
    @Environment(\.colorScheme) var colorScheme

    private let primaryColor = Color(red: 0x2C/255.0, green: 0xA6/255.0, blue: 0xBC/255.0) // Primary500

    private var isDenied: Bool {
        locationManager.authorizationStatus == .denied || locationManager.authorizationStatus == .restricted
    }

    var body: some View {
        ZStack {
            // Background
            Color(.systemBackground)
                .ignoresSafeArea()

            VStack(spacing: 24) {
                Spacer()

                // App Icon
                Image("ic_app_icon")
                    .renderingMode(.template)
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .frame(width: 100, height: 100)
                    .foregroundColor(primaryColor)

                // Title
                Text(isDenied ? "Konum İzni Reddedildi" : "Konum İzni Gerekli")
                    .font(.system(size: 22, weight: .bold))
                    .foregroundColor(.primary)
                    .multilineTextAlignment(.center)

                // Description
                Text(isDenied
                     ? "Uygulamanın çalışabilmesi için konum iznine ihtiyaç vardır. Lütfen Ayarlar'dan konum iznini açın."
                     : "Harita ve navigasyon özelliklerini kullanabilmek için konum izninize ihtiyacımız var.")
                    .font(.system(size: 15))
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 32)

                Spacer()

                // Action Button
                if isDenied {
                    Button(action: openSettings) {
                        HStack(spacing: 8) {
                            Image(systemName: "gearshape")
                                .font(.system(size: 16, weight: .semibold))
                            Text("Ayarları Aç")
                                .font(.system(size: 16, weight: .bold))
                        }
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(primaryColor)
                        .cornerRadius(14)
                    }
                    .padding(.horizontal, 32)
                } else {
                    Button(action: requestPermission) {
                        HStack(spacing: 8) {
                            Image(systemName: "location.fill")
                                .font(.system(size: 16, weight: .semibold))
                            Text("İzin Ver")
                                .font(.system(size: 16, weight: .bold))
                        }
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(primaryColor)
                        .cornerRadius(14)
                    }
                    .padding(.horizontal, 32)
                }

                Spacer()
                    .frame(height: 40)
            }
        }
    }

    private func requestPermission() {
        locationManager.requestAuthorization()
    }

    private func openSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        UIApplication.shared.open(url)
    }
}
