//
//  TutorialView.swift
//  Yolbil Navigasyon
//

import SwiftUI

struct TutorialView: View {
    let onComplete: () -> Void

    @State private var pageIndex: Int = 0

    private let primaryColor = Color(red: 0x2C/255.0, green: 0xA6/255.0, blue: 0xBC/255.0) // Primary500
    private let primaryLightColor = Color(red: 0x2C/255.0, green: 0xA6/255.0, blue: 0xBC/255.0).opacity(0.2) // Primary100

    private let pages: [(image: String, title: LocalizedStringKey, description: LocalizedStringKey)] = [
        (
            image: "tutorial1",
            title: "Hızlı Başlangıç",
            description: "Harita üzerinden bulunduğun konumu anında gör. Alt alandaki arama çubuğu ile gitmek istediğin yeri kolayca bul."
        ),
        (
            image: "tutorial2",
            title: "Güzergah Oluşturma",
            description: "Seçtiğin varış noktasına en uygun rota senin için çizilir. Alternatif yollar da harita üzerinde gösterilir."
        ),
        (
            image: "tutorial3",
            title: "Başlatma ve Sürüş",
            description: "Navigasyonu başlatarak yol trafiğini canlı olarak takip edebilirsin. Sesli yönlendirme ve sürüş modu otomatik devreye girer."
        )
    ]

    var body: some View {
        GeometryReader { proxy in
            Group {
                if proxy.size.width > proxy.size.height {
                    landscapeBody
                } else {
                    portraitBody
                }
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
        }
    }

    private var portraitBody: some View {
        VStack(spacing: 0) {
            Spacer()
                .frame(height: 12)

            // Tutorial Image
            Image(pages[pageIndex].image)
                .resizable()
                .aspectRatio(contentMode: .fit)
                .frame(width: 260, height: 260)
                .id(pageIndex) // Force re-render for animation
                .transition(.opacity)

            Spacer()
                .frame(height: 24)

            // Title and Description
            textBlock

            Spacer()

            // Page Indicators (dots)
            pageIndicators

            Spacer()

            // Navigation Buttons
            navigationButtons
                .padding(.horizontal, 24)
                .padding(.bottom, 24)
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 16)
        .background(Color(.systemBackground))
    }

    private var landscapeBody: some View {
        HStack(spacing: 0) {
            Image(pages[pageIndex].image)
                .resizable()
                .aspectRatio(contentMode: .fit)
                .frame(maxWidth: .infinity, maxHeight: 280)
                .id(pageIndex)
                .transition(.opacity)

            Spacer()
                .frame(width: 24)

            VStack(spacing: 0) {
                textBlock

                Spacer()
                    .frame(height: 16)

                pageIndicators

                Spacer()
                    .frame(height: 16)

                navigationButtons
                    .padding(.bottom, 24)
            }
            .frame(maxWidth: .infinity)
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 16)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(.systemBackground))
    }

    private var textBlock: some View {
        VStack(spacing: 8) {
            Text(pages[pageIndex].title)
                .font(.system(size: 22, weight: .bold))
                .foregroundColor(.primary)
                .multilineTextAlignment(.center)

            Text(pages[pageIndex].description)
                .font(.system(size: 15))
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 20)
        }
        .padding(.horizontal, 12)
    }

    private var pageIndicators: some View {
        HStack(spacing: 8) {
            ForEach(0..<pages.count, id: \.self) { index in
                Circle()
                    .fill(index == pageIndex ? primaryColor : primaryLightColor)
                    .frame(width: 10, height: 10)
            }
        }
    }

    private var navigationButtons: some View {
        HStack(spacing: 16) {
            if pageIndex > 0 {
                Button(action: {
                    withAnimation(.easeInOut(duration: 0.3)) {
                        pageIndex -= 1
                    }
                }) {
                    Text("Geri")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(primaryColor)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(primaryLightColor)
                        .cornerRadius(14)
                }
            } else {
                Spacer()
                    .frame(maxWidth: .infinity)
            }

            Button(action: {
                if pageIndex < pages.count - 1 {
                    withAnimation(.easeInOut(duration: 0.3)) {
                        pageIndex += 1
                    }
                } else {
                    // Tutorial tamamlandı
                    UserDefaults.standard.set(true, forKey: "tutorialShown")
                    onComplete()
                }
            }) {
                Text(pageIndex == pages.count - 1 ? "Tamamla" : "İleri")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 14)
                    .background(primaryColor)
                    .cornerRadius(14)
            }
        }
    }
}
