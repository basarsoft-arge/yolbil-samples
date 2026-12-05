//
//  YBMapViewRepresentable.swift
//  Yolbil Navigasyon
//

import SwiftUI
import YolbilMobileSDK
import CoreLocation

struct YBMapViewRepresentable: UIViewRepresentable {
    @ObservedObject var viewModel: PhoneMapViewModel

    func makeUIView(context: Context) -> YBMapView {
        guard let mapView = viewModel.createMapView() else {
            return YBMapView(frame: .zero)!
        }

        context.coordinator.mapView = mapView

        // Long press to drop destination marker and draw route
        let longPress = UILongPressGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.handleLongPress(_:)))
        longPress.minimumPressDuration = 0.5
        mapView.addGestureRecognizer(longPress)

        // Pan gesture stops following user location — restrict to single finger only
        // so it does not conflict with two-finger pinch/zoom gestures handled by the SDK.
        let pan = UIPanGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.handlePan(_:)))
        pan.maximumNumberOfTouches = 1
        pan.cancelsTouchesInView = false
        mapView.addGestureRecognizer(pan)

        return mapView
    }

    func updateUIView(_ uiView: YBMapView, context: Context) {
        context.coordinator.mapView = uiView
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(viewModel: viewModel)
    }

    class Coordinator {
        let viewModel: PhoneMapViewModel
        weak var mapView: YBMapView?

        init(viewModel: PhoneMapViewModel) {
            self.viewModel = viewModel
        }

        @objc func handleLongPress(_ gesture: UILongPressGestureRecognizer) {
            guard gesture.state == .began,
                  let mapView = mapView else { return }
            
            // Navigasyon aktifken veya rota önizleme ekranı açıkken uzun basarak yeni hedef seçme kapalı.
            // Street View (kapsama secimi veya panorama) acikken de kapali:
            // haritayi o akis sahipleniyor, uzun basinca rota cizmesi hataya
            // yol aciyordu. Android: StreetViewSession.blocksLongPress.
            guard viewModel.navigationState != .navigating,
                  !viewModel.isRouteSheetPresented,
                  !viewModel.streetViewSession.isActive,
                  viewModel.activeMeasureMode == .none else { return }

            let touchPoint = gesture.location(in: mapView)
            let scale = UIScreen.main.scale
            let screenPos = YBScreenPos(x: Float(touchPoint.x * scale), y: Float(touchPoint.y * scale))

            guard let mapPos = mapView.screen(toMap: screenPos),
                  let projection = mapView.getOptions()?.getBaseProjection(),
                  let wgs = projection.toWgs84(mapPos) else {
                return
            }

            let coordinate = CLLocationCoordinate2D(latitude: Double(wgs.getY()), longitude: Double(wgs.getX()))

            DispatchQueue.main.async { [weak self] in
                // Uzun basmada önce konum aksiyon sheet'i açılır.
                self?.viewModel.handleMapLongPress(at: coordinate)
            }
        }

        @objc func handlePan(_ gesture: UIPanGestureRecognizer) {
            if gesture.state == .began {
                DispatchQueue.main.async { [weak self] in
                    guard let self else { return }
                    self.viewModel.stopFollowingUser()
                    self.viewModel.isDeviceOrientationFocused = false
                }
            } else if gesture.state == .changed {
                DispatchQueue.main.async { [weak self] in
                    self?.viewModel.mapInteractionManager.resetInactivityTimer()
                }
            }
        }
    }
}
