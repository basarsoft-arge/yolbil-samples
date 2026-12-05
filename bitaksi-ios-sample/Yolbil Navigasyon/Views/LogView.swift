//
//  LogView.swift
//  Yolbil Navigasyon
//
//  View to display, clear and share field testing/crash logs with color coding and filtering.
//

import SwiftUI

enum LogFilter: String, CaseIterable, Identifiable {
    case all = "Tümü"
    case errors = "Hata & Uyarılar"
    
    var id: String { self.rawValue }
}

struct LogLine: Identifiable {
    let id = UUID()
    let text: String
    let color: Color
    let isBold: Bool
}

struct LogView: View {
    @State private var allLogLines: [LogLine] = []
    @State private var filteredLogLines: [LogLine] = []
    @State private var selectedFilter: LogFilter = .all
    
    var body: some View {
        VStack(spacing: 0) {
            // Filter Picker
            Picker("Filtre", selection: $selectedFilter) {
                ForEach(LogFilter.allCases) { filter in
                    Text(filter.rawValue).tag(filter)
                }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .padding(.top, 10)
            
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 6) {
                    if filteredLogLines.isEmpty {
                        Text("Gösterilecek log bulunamadı.")
                            .foregroundColor(.secondary)
                            .italic()
                            .padding()
                    } else {
                        ForEach(filteredLogLines) { line in
                            if #available(iOS 15.0, *) {
                                Text(line.text)
                                    .font(.system(.caption2, design: .monospaced))
                                    .foregroundColor(line.color)
                                    .fontWeight(line.isBold ? .bold : .regular)
                                    .textSelection(.enabled)
                            } else {
                                Text(line.text)
                                    .font(.system(.caption2, design: .monospaced))
                                    .foregroundColor(line.color)
                                    .fontWeight(line.isBold ? .bold : .regular)
                            }
                        }
                    }
                }
                .padding()
            }
            .background(Color(.systemGray6))
            .cornerRadius(8)
            .padding()
            .onChange(of: selectedFilter) { _ in
                applyFilter()
            }
            
            HStack(spacing: 20) {
                Button(action: refreshLogs) {
                    Label("Yenile", systemImage: "arrow.clockwise")
                        .padding(.vertical, 8)
                        .padding(.horizontal, 16)
                        .background(Color.blue)
                        .foregroundColor(.white)
                        .cornerRadius(8)
                }
                
                if let fileURL = Logger.getLogFileURL(), FileManager.default.fileExists(atPath: fileURL.path) {
                    Button(action: shareLogFile) {
                        Label("Paylaş", systemImage: "square.and.arrow.up")
                            .padding(.vertical, 8)
                            .padding(.horizontal, 16)
                            .background(Color.green)
                            .foregroundColor(.white)
                            .cornerRadius(8)
                    }
                }
                
                Button(action: clearLogs) {
                    Label("Temizle", systemImage: "trash")
                        .padding(.vertical, 8)
                        .padding(.horizontal, 16)
                        .background(Color.red)
                        .foregroundColor(.white)
                        .cornerRadius(8)
                }
            }
            .padding(.bottom, 20)
        }
        .navigationTitle("Saha Testi Logları")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            refreshLogs()
        }
    }
    
    private func refreshLogs() {
        let allLogs = Logger.getLogs()
        let rawLines = allLogs.components(separatedBy: .newlines)
        
        // Performance limit (show last 3000 lines)
        let maxLines = 3000
        let truncatedLines = rawLines.suffix(maxLines)
        
        var parsed: [LogLine] = []
        var isInCrashReport = false
        
        for line in truncatedLines {
            if line.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { continue }
            
            var color: Color = .primary
            var isBold = false
            
            if line.contains("CRASH REPORT") {
                isInCrashReport = !line.contains("==========") || line.contains("REPORT")
                color = .red
                isBold = true
            } else if isInCrashReport {
                color = .red
                isBold = true
            } else if line.contains("[ERROR]") {
                color = .red
                isBold = true
            } else if line.contains("[WARN]") {
                color = .orange
                isBold = true
            } else if line.contains("[DEBUG]") {
                color = .gray
            }
            
            parsed.append(LogLine(text: line, color: color, isBold: isBold))
        }
        
        self.allLogLines = parsed
        applyFilter()
    }
    
    private func applyFilter() {
        switch selectedFilter {
        case .all:
            filteredLogLines = allLogLines
        case .errors:
            filteredLogLines = allLogLines.filter { $0.color == .red || $0.color == .orange }
        }
    }
    
    private func clearLogs() {
        Logger.clearLogs()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
            self.refreshLogs()
        }
    }
    
    private func shareLogFile() {
        guard let fileURL = Logger.getLogFileURL(), FileManager.default.fileExists(atPath: fileURL.path) else { return }
        
        let activityVC = UIActivityViewController(activityItems: [fileURL], applicationActivities: nil)
        
        if let popoverController = activityVC.popoverPresentationController {
            popoverController.sourceView = UIApplication.shared.connectedScenes
                .compactMap { $0 as? UIWindowScene }
                .flatMap { $0.windows }
                .first(where: { $0.isKeyWindow })
            popoverController.sourceRect = CGRect(x: UIScreen.main.bounds.width / 2, y: UIScreen.main.bounds.height / 2, width: 0, height: 0)
            popoverController.permittedArrowDirections = []
        }
        
        if let rootVC = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .flatMap({ $0.windows })
            .first(where: { $0.isKeyWindow })?
            .rootViewController {
            
            var topVC = rootVC
            while let presentedVC = topVC.presentedViewController {
                topVC = presentedVC
            }
            topVC.present(activityVC, animated: true, completion: nil)
        }
    }
}
