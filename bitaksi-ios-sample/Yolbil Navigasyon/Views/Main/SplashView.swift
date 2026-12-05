import SwiftUI

struct SplashView: View {
    @State private var logoScale: CGFloat = 0.5
    @State private var logoRotation: Double = 0.0

    var body: some View {
        ZStack {
            // Tema yüzeyini kullan.
            AppColors.controlSurface
                .ignoresSafeArea()

            // Logo ve uygulama adı aynı vurgu rengini kullanır.
            VStack {
                Spacer()
                Image("ic_app_icon")
                    .renderingMode(.template)
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .frame(width: 140, height: 140)
                    .foregroundColor(AppColors.controlAccent)
                    .scaleEffect(logoScale)
                    .rotationEffect(.degrees(logoRotation))
                Spacer()
            }
            
            VStack {
                Spacer()
                Image("ic_app_name")
                    .renderingMode(.template)
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .frame(width: 120, height: 40)
                    .foregroundColor(AppColors.controlAccent)
                    .padding(.bottom, 30)
            }
        }
        .onAppear {
            // fast out slow in rotation & scale animations
            withAnimation(.interactiveSpring(response: 1.0, dampingFraction: 0.7, blendDuration: 0)) {
                logoScale = 1.0
                logoRotation = 360.0
            }
        }
    }
}

struct SplashView_Previews: PreviewProvider {
    static var previews: some View {
        SplashView()
    }
}
