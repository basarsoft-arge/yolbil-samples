//
//  CarPlayPhoneCover.swift
//  Yolbil Navigasyon
//
//  CarPlay haritası aktifken telefon haritasının yerine gösterilir
//  (Android: AndroidAutoPhoneCover). Çizimi render kararı durdurur.
//

import SwiftUI

struct CarPlayPhoneCover: View {
    var body: some View {
        ZStack {
            AppColors.neutral100
                .ignoresSafeArea()

            VStack(spacing: 0) {
                Image("ic_app_icon")
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .padding(18)
                    .frame(width: 96, height: 96)
                    .background(AppColors.neutral50)
                    .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                    .shadow(color: .black.opacity(0.08), radius: 2, y: 1)

                Text("CarPlay'e bağlısınız")
                    .font(.system(size: 21, weight: .semibold))
                    .foregroundColor(AppColors.neutral900)
                    .padding(.top, 28)

                Text("YOLBİL araç ekranından kullanılıyor.")
                    .font(.system(size: 15))
                    .foregroundColor(AppColors.neutral600)
                    .padding(.top, 8)
            }
            .multilineTextAlignment(.center)
            .frame(maxWidth: 420)
            .padding(.horizontal, 32)
            .accessibilityElement(children: .combine)
        }
    }
}

#Preview {
    CarPlayPhoneCover()
}
