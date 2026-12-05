//
//  POICategorySheetView.swift
//  Yolbil Navigasyon
//
//  Bottom sheet view for POI category selection - matches Android reference
//

import SwiftUI

/// View for displaying POI category grid in a bottom sheet
struct POICategorySheetView: View {
    @Binding var isPresented: Bool
    @Binding var selectedCategory: POICategory?
    @Binding var isSearching: Bool
    var onCategorySelected: (POICategory) -> Void
    
    @State private var showAllCategories = true
    
    private let columns = [
        GridItem(.flexible()),
        GridItem(.flexible()),
        GridItem(.flexible()),
        GridItem(.flexible()),
        GridItem(.flexible())
    ]
    
    var body: some View {
        VStack(spacing: 16) {
            // Drag handle
            RoundedRectangle(cornerRadius: 2.5)
                .fill(Color.secondary.opacity(0.5))
                .frame(width: 40, height: 5)
                .padding(.top, 8)
            

            
            // Category grid
            ScrollView {
                LazyVGrid(columns: columns, spacing: 16) {
                    ForEach(displayedCategories) { category in
                        categoryButton(for: category)
                    }
                    
                    // Show less/more button
                    toggleButton
                }
                .padding(.horizontal, 16)
            }
            
            Spacer()
        }
        .background(Color(.systemBackground))
    }
    
    private var displayedCategories: [POICategory] {
        if showAllCategories {
            return POICategory.allCases
        } else {
            return Array(POICategory.allCases.prefix(15))
        }
    }
    
    @ViewBuilder
    private func categoryButton(for category: POICategory) -> some View {
        Button(action: {
            selectedCategory = category
            onCategorySelected(category)
        }) {
            VStack(spacing: 8) {
                ZStack {
                    Circle()
                        .fill(Color(hex: category.iconColorHex))
                        .frame(width: 50, height: 50)
                    
                    CategoryIconView(iconName: category.iconName, size: 22)
                        .foregroundColor(.white)
                }
                
                Text(category.displayName)
                    .font(.system(size: 11))
                    .foregroundColor(.primary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
        }
        .disabled(isSearching)
    }
    
    @ViewBuilder
    private var toggleButton: some View {
        Button(action: {
            withAnimation(.spring()) {
                showAllCategories.toggle()
            }
        }) {
            VStack(spacing: 8) {
                ZStack {
                    Circle()
                        .fill(Color.red)
                        .frame(width: 50, height: 50)
                    
                    Image(systemName: showAllCategories ? "xmark" : "ellipsis")
                        .font(.system(size: 22, weight: .bold))
                        .foregroundColor(.white)
                }
                
                Text(showAllCategories ? "Daha Az" : "Daha Fazla")
                    .font(.system(size: 11))
                    .foregroundColor(.primary)
                    .lineLimit(1)
            }
        }
    }
}

// MARK: - Color Extension for Hex support

extension Color {
    init(hex: String) {
        let hex = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var int: UInt64 = 0
        Scanner(string: hex).scanHexInt64(&int)
        let a, r, g, b: UInt64
        switch hex.count {
        case 3: // RGB (12-bit)
            (a, r, g, b) = (255, (int >> 8) * 17, (int >> 4 & 0xF) * 17, (int & 0xF) * 17)
        case 6: // RGB (24-bit)
            (a, r, g, b) = (255, int >> 16, int >> 8 & 0xFF, int & 0xFF)
        case 8: // ARGB (32-bit)
            (a, r, g, b) = (int >> 24, int >> 16 & 0xFF, int >> 8 & 0xFF, int & 0xFF)
        default:
            (a, r, g, b) = (1, 1, 1, 0)
        }
        
        self.init(
            .sRGB,
            red: Double(r) / 255,
            green: Double(g) / 255,
            blue: Double(b) / 255,
            opacity: Double(a) / 255
        )
    }
}

#Preview {
    POICategorySheetView(
        isPresented: .constant(true),
        selectedCategory: .constant(nil),
        isSearching: .constant(false),
        onCategorySelected: { _ in }
    )
}
