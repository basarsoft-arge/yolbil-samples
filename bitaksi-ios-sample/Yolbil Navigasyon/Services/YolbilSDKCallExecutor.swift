//
//  YolbilSDKCallExecutor.swift
//  Yolbil Navigasyon
//

import Foundation
import YolbilMobileSDK

protocol YolbilSDKCallExecuting {
    func run<T>(_ block: @escaping () -> T?, endpointName: String) -> Result<T?, Error>
}

final class YolbilSDKCallExecutor: YolbilSDKCallExecuting {
    func run<T>(_ block: @escaping () -> T?, endpointName: String) -> Result<T?, Error> {
        var output: T?

        do {
            try YBExceptionWrapper.catchException {
                output = block()
            }
            return .success(output)
        } catch {
            let nsError = error as NSError
            let reason = nsError.userInfo["ExceptionReason"] as? String
            let detailMessage = reason ?? nsError.localizedDescription
            let message = detailMessage.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                ? "Yolbil search servisine ulasilamadi"
                : detailMessage
            CrashlyticsReporter.recordSDKException(
                message,
                errorCode: nsError.code,
                originalDomain: nsError.domain,
                endpointName: endpointName,
                httpStatus: Self.httpStatus(from: nsError)
            )
            return .failure(ServiceRequestError.sdkException(message))
        }
    }

    private static func httpStatus(from error: NSError) -> Int? {
        let keys = ["HTTPStatusCode", "http_status", "statusCode"]
        for key in keys {
            if let value = error.userInfo[key] as? Int {
                return value
            }
            if let value = error.userInfo[key] as? NSNumber {
                return value.intValue
            }
            if let value = error.userInfo[key] as? String, let status = Int(value) {
                return status
            }
        }
        return nil
    }
}
