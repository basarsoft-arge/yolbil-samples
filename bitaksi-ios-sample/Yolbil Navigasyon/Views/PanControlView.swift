//
//  PanControlView.swift
//  Yolbil Navigasyon
//
//  SwiftUI overlay with directional pan buttons and re-center button
//

import SwiftUI

struct PanControlView: View {
    @ObservedObject var interactionManager: MapInteractionManager
    
    var body: some View {
        VStack(spacing: 0) {
            // Re-center button at the top
            Button(action: {
                interactionManager.recenterCamera()
            }) {
                Image(systemName: "location.fill")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundColor(.white)
                    .frame(width: 48, height: 48)
                    .background(Color.blue)
                    .cornerRadius(12)
                    .shadow(color: .black.opacity(0.3), radius: 4, x: 0, y: 2)
            }
            .padding(.bottom, 12)
            
            // Directional buttons grid
            VStack(spacing: 4) {
                // Up button
                PanDirectionButton(
                    icon: "arrow.up",
                    action: { interactionManager.moveCamera(direction: .up) }
                )
                
                HStack(spacing: 4) {
                    // Left button
                    PanDirectionButton(
                        icon: "arrow.left",
                        action: { interactionManager.moveCamera(direction: .left) }
                    )
                    
                    // Center spacer (or could add a stop/center button here)
                    Color.clear
                        .frame(width: 48, height: 48)
                    
                    // Right button
                    PanDirectionButton(
                        icon: "arrow.right",
                        action: { interactionManager.moveCamera(direction: .right) }
                    )
                }
                
                // Down button
                PanDirectionButton(
                    icon: "arrow.down",
                    action: { interactionManager.moveCamera(direction: .down) }
                )
            }
        }
        .padding(12)
        .background(
            RoundedRectangle(cornerRadius: 16)
                .fill(Color(.systemBackground))
                .shadow(color: .black.opacity(0.2), radius: 8, x: 0, y: 4)
        )
        .opacity(interactionManager.isPanning ? 1.0 : 0.0)
        .animation(.easeInOut(duration: 0.3), value: interactionManager.isPanning)
    }
}

private struct PanDirectionButton: View {
    let icon: String
    let action: () -> Void
    
    var body: some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 16, weight: .semibold))
                .foregroundColor(.primary)
                .frame(width: 48, height: 48)
                .background(Color(.secondarySystemBackground))
                .cornerRadius(8)
        }
        .buttonStyle(PlainButtonStyle())
    }
}

#Preview {
    ZStack {
        Color.gray.opacity(0.3)
        
        VStack {
            Spacer()
            HStack {
                Spacer()
                PanControlView(interactionManager: {
                    let manager = MapInteractionManager()
                    manager.enterPanMode()
                    return manager
                }())
                .padding()
            }
        }
    }
}
