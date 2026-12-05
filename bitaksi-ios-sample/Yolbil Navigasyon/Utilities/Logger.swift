//
//  Logger.swift
//  Yolbil Navigasyon
//
//  Centralized logging utility that writes to console and persistently to a file.
//  Errors and warnings are forwarded to Crashlytics as non-fatal events and breadcrumbs.
//

import Foundation

public enum LogLevel: String {
    case info = "INFO"
    case warning = "WARN"
    case error = "ERROR"
    case debug = "DEBUG"
}

public class Logger {
    private static let logQueue = DispatchQueue(label: "com.basarsoft.yolbil.logger", qos: .utility)

    // logQueue dışından erişilmez — eş zamanlı log() çağrılarında data race önlenir.
    private static let dateFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd HH:mm:ss.SSS"
        return f
    }()

    private static var logFileURL: URL? {
        let fileManager = FileManager.default
        guard let docsDir = fileManager.urls(for: .documentDirectory, in: .userDomainMask).first else { return nil }
        return docsDir.appendingPathComponent("navigation_logs.txt")
    }

    public static func log(
        _ message: String,
        level: LogLevel = .info,
        errorCode: Int = -1,
        endpointName: String? = nil,
        file: String = #file,
        function: String = #function,
        line: Int = #line
    ) {
        let filename = URL(fileURLWithPath: file).lastPathComponent

        // Forward to Crashlytics on the caller's thread (before the async dispatch).
        // Raw message geçirilir; CrashlyticsReporter içinde sanitize yapılır.
        switch level {
        case .error:
            CrashlyticsReporter.recordNonFatal(
                message,
                errorCode: errorCode,
                endpointName: endpointName
            )
        case .warning:
            CrashlyticsReporter.log(message)
        default:
            break
        }

        // Tarih biçimlendirme, konsol ve dosya yazımı logQueue'da serileştirilir.
        logQueue.async {
            let timestamp = dateFormatter.string(from: Date())
            let formattedMessage = "[\(timestamp)] [\(level.rawValue)] [\(filename):\(line) \(function)] -> \(message)\n"

            print(formattedMessage, terminator: "")

            guard let url = logFileURL else { return }
            do {
                if !FileManager.default.fileExists(atPath: url.path) {
                    try formattedMessage.write(to: url, atomically: true, encoding: .utf8)
                } else {
                    if let fileHandle = try? FileHandle(forWritingTo: url) {
                        fileHandle.seekToEndOfFile()
                        if let data = formattedMessage.data(using: .utf8) {
                            fileHandle.write(data)
                        }
                        fileHandle.closeFile()
                    }
                }
            } catch {
                print("Logger error: Failed to write to log file: \(error.localizedDescription)")
            }
        }
    }
    
    public static func getLogs() -> String {
        guard let url = logFileURL, FileManager.default.fileExists(atPath: url.path) else {
            return "Kayıtlı log bulunamadı."
        }
        do {
            return try String(contentsOf: url, encoding: .utf8)
        } catch {
            return "Log dosyası okunamadı: \(error.localizedDescription)"
        }
    }
    
    public static func clearLogs() {
        logQueue.async {
            guard let url = logFileURL else { return }
            try? FileManager.default.removeItem(at: url)
            Logger.log("Loglar temizlendi.", level: .info)
        }
    }
    
    public static func getLogFileURL() -> URL? {
        return logFileURL
    }
    
}
