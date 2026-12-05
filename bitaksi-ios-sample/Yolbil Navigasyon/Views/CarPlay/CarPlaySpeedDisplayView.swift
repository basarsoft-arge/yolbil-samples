//
//  CarPlaySpeedDisplayView.swift
//  Yolbil Navigasyon
//
//  Speed limit and current speed display for CarPlay
//

import UIKit
import Combine

/// UIKit-based speed display view for CarPlay
/// (solda anlık hız, sağda hız limiti; hız 0 ise sadece limit, limit yoksa sadece hız).
/// Hız aşımında göstergenin içi beyaz kalır, yalnızca kenarı pembe nabız atar.
class CarPlaySpeedDisplayView: UIView {

    // MARK: - Properties

    /// Android Auto: isRoutingStarted — HUD sadece rota başladıktan sonra çizilir.
    var isNavigationActive: Bool = false {
        didSet {
            guard isNavigationActive != oldValue else { return }
            if !isNavigationActive {
                // Android Auto: AANavigationDataHolder.clear() hız ve limiti sıfırlar
                currentSpeed = 0
                speedLimit = 0
            }
            refresh(force: true)
        }
    }

    private var cancellables = Set<AnyCancellable>()
    private var currentSpeed: Int = 0
    private var speedLimit: Int = 0
    private var lastSpeed: Int = -1
    private var lastLimit: Int = -1
    private var pulseTimer: Timer?

    /// AA HUD dp ölçüleri. DHU 800×480 px'i density 1 ile, CarPlay (Standard) aynı
    /// 800×480 px'i @2x ile çizdiği için 1 dp ≈ 0.5 pt.
    private let dpToPt: CGFloat = 0.5

    private var isSpeeding: Bool {
        let currentDisplay = max(0, currentSpeed)
        return speedLimit > 0 && currentDisplay > 0 && currentDisplay > speedLimit
    }

    // MARK: - Initialization

    override init(frame: CGRect) {
        super.init(frame: frame)
        setupUI()
        setupObservers()
    }

    required init?(coder: NSCoder) {
        super.init(coder: coder)
        setupUI()
        setupObservers()
    }

    deinit {
        pulseTimer?.invalidate()
    }

    // MARK: - Setup

    private func setupUI() {
        backgroundColor = .clear
        isOpaque = false
        isUserInteractionEnabled = false
        contentMode = .redraw
    }

    private func setupObservers() {
        // Observe SharedNavigationState for speed updates
        SharedNavigationState.shared.$currentSpeedKmh
            .combineLatest(SharedNavigationState.shared.$speedLimitKmh)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] speed, limit in
                self?.updateSpeed(current: speed, limit: limit)
            }
            .store(in: &cancellables)
    }

    // MARK: - Update

    private func updateSpeed(current: Int, limit: Int) {
        guard isNavigationActive else { return }
        currentSpeed = current
        speedLimit = limit
        refresh(force: false)
    }

    private func refresh(force: Bool) {
        isHidden = !(isNavigationActive && SettingsManager.shared.speedLimitEnabled)

        // Android Auto: bitmap yalnızca hız/limit değiştiğinde yeniden üretilir
        if force || currentSpeed != lastSpeed || speedLimit != lastLimit {
            lastSpeed = currentSpeed
            lastLimit = speedLimit
            invalidateIntrinsicContentSize()
            setNeedsDisplay()
        }
        updatePulseTimer()
    }

    
    private func updatePulseTimer() {
        let shouldPulse = isSpeeding && !isHidden
        if shouldPulse, pulseTimer == nil {
            let timer = Timer(timeInterval: 1.0 / 30.0, repeats: true) { [weak self] _ in
                self?.setNeedsDisplay()
            }
            RunLoop.main.add(timer, forMode: .common)
            pulseTimer = timer
        } else if !shouldPulse, let timer = pulseTimer {
            timer.invalidate()
            pulseTimer = nil
        }
    }

    // MARK: - Drawing (Android Auto renderSpeedHudBitmap)

    private var hudSize: CGSize {
        let circleSize = 72 * dpToPt
        let spacing = 8 * dpToPt
        let hasLimit = speedLimit > 0
        let showSpeed = max(0, currentSpeed) > 0
        let glowPad = isSpeeding ? 6 * dpToPt : 0

        let w: CGFloat
        if showSpeed && hasLimit {
            w = (circleSize * 2) + spacing + glowPad * 2
        } else if showSpeed {
            w = circleSize + glowPad * 2
        } else if hasLimit {
            w = circleSize
        } else {
            w = 0
        }
        let h = showSpeed ? circleSize + glowPad * 2 : circleSize
        return CGSize(width: w, height: h)
    }

    override func draw(_ rect: CGRect) {
        let circleSize = 72 * dpToPt
        let spacing = 8 * dpToPt

        let hasLimit = speedLimit > 0
        let currentDisplay = max(0, currentSpeed)
        let showSpeed = currentDisplay > 0
        let isSpeeding = self.isSpeeding

        let glowPad = isSpeeding ? 6 * dpToPt : 0

        let r = circleSize * 0.45
        let strokeW = 5 * dpToPt
        let rInner = r - (strokeW / 2)
        let cy = hudSize.height / 2
        let offsetX = glowPad

        let font = UIFont.systemFont(ofSize: circleSize * 0.45, weight: .bold)

        // --- Anlık Hız Göstergesi (Sol Taraf) — sadece hız > 0 ise çiz ---
        if showSpeed {
            let currentCx = offsetX + circleSize / 2

            if isSpeeding {
                // Pulse animasyonu: sinüs dalgası ile yumuşak alpha geçişi (1.2s döngü)
                let ms = UInt64(Date().timeIntervalSince1970 * 1000)
                let t = Double(ms % 1200) / 1200.0
                let pulsePhase = CGFloat(sin(t * 2.0 * Double.pi) * 0.5 + 0.5)

                // Pulse alpha: 0.85 → 1.0 → 0.85
                let pulseAlpha = 0.85 + 0.15 * pulsePhase

                // Dış glow halkası (açık pembe, pulse ile genişler)
                let glowAlpha = (80 * pulsePhase) / 255
                let glowRadius = r + (3 * dpToPt) + (3 * dpToPt * pulsePhase)
                fillCircle(center: CGPoint(x: currentCx, y: cy), radius: glowRadius,
                           color: UIColor(red: 255 / 255, green: 182 / 255, blue: 213 / 255, alpha: glowAlpha))

                // İç beyaz kalır, yalnızca kenar açık pembe nabız atar
                fillCircle(center: CGPoint(x: currentCx, y: cy), radius: r, color: .white)
                strokeCircle(center: CGPoint(x: currentCx, y: cy), radius: rInner, lineWidth: strokeW,
                             color: UIColor(red: 255 / 255, green: 182 / 255, blue: 210 / 255, alpha: pulseAlpha))

                // Siyah yazı
                drawCenteredText("\(currentDisplay)", centerX: currentCx, centerY: cy, font: font, color: .black)
            } else {
                // Normal durum: beyaz arka plan, koyu gri kenar, siyah yazı
                fillCircle(center: CGPoint(x: currentCx, y: cy), radius: r, color: .white)
                strokeCircle(center: CGPoint(x: currentCx, y: cy), radius: rInner, lineWidth: strokeW,
                             color: UIColor(white: 0x44 / 255, alpha: 1)) // Android Color.DKGRAY

                drawCenteredText("\(currentDisplay)", centerX: currentCx, centerY: cy, font: font, color: .black)
            }
        }

        // --- Hız Sınırı Göstergesi ---
        if hasLimit {
            // Hız gösteriliyorsa sağ tarafta, gösterilmiyorsa tek başına ortada
            let limitCx = showSpeed
                ? offsetX + circleSize + spacing + (circleSize / 2)
                : circleSize / 2

            fillCircle(center: CGPoint(x: limitCx, y: cy), radius: r, color: .white)
            strokeCircle(center: CGPoint(x: limitCx, y: cy), radius: rInner, lineWidth: strokeW,
                         color: UIColor(red: 1, green: 0, blue: 0, alpha: 1)) // Android Color.RED

            drawCenteredText("\(speedLimit)", centerX: limitCx, centerY: cy, font: font, color: .black)
        }
    }

    private func fillCircle(center: CGPoint, radius: CGFloat, color: UIColor) {
        color.setFill()
        UIBezierPath(arcCenter: center, radius: radius, startAngle: 0, endAngle: .pi * 2, clockwise: true).fill()
    }

    private func strokeCircle(center: CGPoint, radius: CGFloat, lineWidth: CGFloat, color: UIColor) {
        let path = UIBezierPath(arcCenter: center, radius: radius, startAngle: 0, endAngle: .pi * 2, clockwise: true)
        path.lineWidth = lineWidth
        color.setStroke()
        path.stroke()
    }

    /// Android: textY = cy - (descent + ascent) / 2 ile dikeyde ortalanmış metin
    private func drawCenteredText(_ text: String, centerX: CGFloat, centerY: CGFloat, font: UIFont, color: UIColor) {
        let attributes: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color]
        let size = (text as NSString).size(withAttributes: attributes)
        let baselineY = centerY + (font.ascender + font.descender) / 2
        (text as NSString).draw(
            at: CGPoint(x: centerX - size.width / 2, y: baselineY - font.ascender),
            withAttributes: attributes
        )
    }

    // MARK: - Sizing

    override var intrinsicContentSize: CGSize {
        return hudSize
    }
}
