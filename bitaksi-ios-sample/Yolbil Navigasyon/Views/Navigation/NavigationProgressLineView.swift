//
//  NavigationProgressLineView.swift
//  Yolbil Navigasyon
//
//  Rota ilerleme çizgisi. Android `NavigationProgressLine` karşılığı.
//

import SwiftUI

struct NavigationProgressLineView: View {
    let remainingMeters: Double
    let initialMeters: Double

    private let lineHeight: CGFloat = 4
    private let dotSize: CGFloat = 6

    private var progress: CGFloat {
        guard initialMeters > 0, remainingMeters.isFinite else { return 0 }
        let current = min(max(remainingMeters, 0), initialMeters)
        return 1 - CGFloat(current / initialMeters)
    }

    var body: some View {
        GeometryReader { proxy in
            let width = proxy.size.width
            let filled = width * progress

            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 2)
                    .fill(Color(red: 1.0, green: 165.0 / 255.0, blue: 0.0)) // #FFA500
                    .frame(height: lineHeight)

                RoundedRectangle(cornerRadius: 2)
                    .fill(Color(red: 76.0 / 255.0, green: 175.0 / 255.0, blue: 80.0 / 255.0)) // #4CAF50
                    .frame(width: filled, height: lineHeight)

                Circle()
                    .fill(Color.red)
                    .overlay(Circle().stroke(Color.white, lineWidth: 1))
                    .frame(width: dotSize, height: dotSize)
                    .offset(x: filled - dotSize / 2)
            }
            .frame(width: width, height: proxy.size.height, alignment: .leading)
            .animation(.easeInOut(duration: 0.5), value: progress)
        }
        .frame(height: dotSize * 2)
    }
}

#Preview {
    VStack(spacing: 24) {
        NavigationProgressLineView(remainingMeters: 8000, initialMeters: 10000)
        NavigationProgressLineView(remainingMeters: 5000, initialMeters: 10000)
        NavigationProgressLineView(remainingMeters: 500, initialMeters: 10000)
    }
    .padding(16)
    .background(Color.gray.opacity(0.3))
}
