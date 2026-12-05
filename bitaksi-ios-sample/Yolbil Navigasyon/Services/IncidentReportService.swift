//
//  IncidentReportService.swift
//  Yolbil Navigasyon
//
//  POST api/v1/Issue/Create feedback endpoint'i ile yol durumu bildirimi gönderir.
//  Android referansı: MapIncidentDelegate + FeedbackService (api/v1/Issue/Create)
//

import Foundation
import CoreLocation

enum IncidentReportError: Error, LocalizedError {
    case missingCustomerId
    case missingLocation
    case invalidURL
    case invalidResponse
    case transport(Error)
    case serverRejected(message: String?)

    var errorDescription: String? {
        switch self {
        case .missingCustomerId: return String(localized: "Firma kodu tanımsız.", bundle: LanguageChangeHelper.bundle)
        case .missingLocation: return String(localized: "Bildirim gönderilebilmesi için konum bilgisi gerekli.", bundle: LanguageChangeHelper.bundle)
        case .invalidURL: return String(localized: "Bildirim adresi geçersiz.", bundle: LanguageChangeHelper.bundle)
        case .invalidResponse: return String(localized: "Sunucudan geçerli bir yanıt alınamadı.", bundle: LanguageChangeHelper.bundle)
        case .transport(let error): return error.localizedDescription
        case .serverRejected(let message): return message ?? String(localized: "Bildirim sunucuya gönderilemedi.", bundle: LanguageChangeHelper.bundle)
        }
    }
}

final class IncidentReportService {

    struct CreateRequest: Encodable {
        let customerId: String
        let latitude: Double
        let longitude: Double
        let description: String
        let insertedBy: String
        let issueType: Int
    }

    private struct CreateResponse: Decodable {
        struct ReturnObject: Decodable {
            let key: String?
        }
        let returnObject: ReturnObject?
        let message: String?
        let type: Int?
    }

    private let session: URLSession

    init(session: URLSession = IncidentReportService.makeSession()) {
        self.session = session
    }

    func submit(
        type: IncidentType,
        location: CLLocationCoordinate2D,
        completion: @escaping (Result<Void, IncidentReportError>) -> Void
    ) {
        let customerId = Constants.API.feedbackCustomerId
        guard !customerId.trimmingCharacters(in: .whitespaces).isEmpty else {
            completion(.failure(.missingCustomerId))
            return
        }

        let base = Constants.API.feedbackBaseURL.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let path = Constants.API.feedbackIssueCreatePath.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard let url = URL(string: base + "/" + path) else {
            completion(.failure(.invalidURL))
            return
        }

        let payload = CreateRequest(
            customerId: customerId,
            latitude: location.latitude,
            longitude: location.longitude,
            description: type.apiDescription,
            insertedBy: customerId,
            issueType: type.apiIssueType
        )

        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")

        do {
            request.httpBody = try JSONEncoder().encode(payload)
        } catch {
            completion(.failure(.transport(error)))
            return
        }

        session.dataTask(with: request) { data, response, error in
            if let error {
                completion(.failure(.transport(error)))
                return
            }

            guard let httpResponse = response as? HTTPURLResponse,
                  (200...299).contains(httpResponse.statusCode),
                  let data else {
                completion(.failure(.invalidResponse))
                return
            }

            do {
                let decoded = try JSONDecoder().decode(CreateResponse.self, from: data)
                if decoded.type == 1 {
                    completion(.success(()))
                } else {
                    completion(.failure(.serverRejected(message: decoded.message)))
                }
            } catch {
                completion(.failure(.invalidResponse))
            }
        }.resume()
    }

    private static func makeSession() -> URLSession {
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = 60
        configuration.timeoutIntervalForResource = 60
        return URLSession(configuration: configuration)
    }
}
