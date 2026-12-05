//
//  YolbilMapViewProtocol.swift
//  Yolbil Navigasyon
//

import UIKit
import GLKit
import YolbilMobileSDK

/// Telefon ve CarPlay haritalarının ortak yüzeyi.

protocol YolbilMapViewProtocol: UIView {
    func getLayers() -> YBLayers!
    func getOptions() -> YBOptions!
    func getFocusPos() -> YBMapPos!
    func getRotation() -> Float
    func getZoom() -> Float

    func pan(_ deltaPos: YBMapVec!, durationSeconds: Float)
    func setFocus(_ pos: YBMapPos!, durationSeconds: Float)
    func setRotation(_ angle: Float, durationSeconds: Float)
    func setTilt(_ tilt: Float, durationSeconds: Float)
    func setZoom(_ zoom: Float, durationSeconds: Float)
    func zoom(_ deltaZoom: Float, durationSeconds: Float)
    func zoom(_ deltaZoom: Float, targetPos: YBMapPos!, durationSeconds: Float)
    func move(toFit mapBounds: YBMapBounds!, screenBounds: YBScreenBounds!, integerZoom: Bool, durationSeconds: Float)
    func move(toFit mapBounds: YBMapBounds!, screenBounds: YBScreenBounds!, integerZoom: Bool, resetRotation: Bool, resetTilt: Bool, durationSeconds: Float)

    func setFollowBlueDot(_ enabled: Bool)
    func setFollowBlueDot(_ enabled: Bool, zoom: Float, durationSeconds: Float)
    func isFollowBlueDot() -> Bool

    func screen(toMap screenPos: YBScreenPos!) -> YBMapPos!
    func map(toScreen mapPos: YBMapPos!) -> YBScreenPos!

    func setMapEventListener(_ mapEventListener: YBMapEventListener!)
    func setRenderDisabled(_ disabled: Bool)

    func onPanGestureBegan()
    func onPanGestureChanged(withTranslation translation: CGPoint)
    func onPanGestureEnded(withTranslation translation: CGPoint)
    func onPanGestureCancelled()
}

extension YBMapView: YolbilMapViewProtocol {}
extension YBCarPlayMapView: YolbilMapViewProtocol {}

// MARK: - GL Context Ownership

extension YolbilMapViewProtocol {

    /// Bu haritanın kendi GL context'i bağlıyken `body`'yi çalıştırır, sonra
    /// önceki context'i geri yükler.
    ///
    /// NEDEN GEREKLİ — SDK'daki `GLResourceManager::deleteResource` şu kararı
    /// veriyor:
    ///
    /// ```cpp
    /// if (std::this_thread::get_id() == getGLThreadId()) {
    ///     resource->destroy();          // hemen sil
    /// } else {
    ///     _deleteQueue.push_back(...);  // kuyruğa al, render thread'inde işle
    /// }
    /// ```
    ///
    /// Karar yalnızca **thread kimliğine** bakıyor, o an hangi GL context'in
    /// bağlı olduğuna değil. Android'de her `MapView` kendi `GLSurfaceView`
    /// thread'inde, Android Auto yüzeyi de kendi EGL thread'inde çizdiği için
    /// thread kimlikleri farklı olur ve bu kontrol doğru çalışır.
    ///
    /// iOS'ta ise hem `YBMapView` hem `YBCarPlayMapView` birer `GLKView`'dir ve
    /// ikisi de **ana thread'de** çizer. Dolayısıyla iki haritanın
    /// `GLResourceManager`'ı da ana thread kimliğini saklar; ana thread'de
    /// yapılan her kaynak bırakma "doğru thread'deyim" sanıp `glDeleteProgram`'ı
    /// hemen çağırır — o sırada bağlı olan context diğer haritanınki olabilir.
    /// Sonuç: `Shader::destroy`'da `GL_INVALID_VALUE` (0x501) ve ondan sonra o
    /// context'te her karede başarısız çizim (siyah altlık).
    ///
    /// Bu sarmalayıcı, GL kaynağı serbest bırakan işlemlerden önce doğru
    /// context'i bağlayarak hemen-silme yolunu güvenli hale getirir.
    func withOwnedGLContext(_ body: () -> Void) {
        guard let glView = self as? GLKView else {
            body()
            return
        }
        let context = glView.context

        let previousContext = EAGLContext.current()
        guard previousContext !== context else {
            body()
            return
        }

        let didBind = EAGLContext.setCurrent(context)
        body()
        if didBind {
            EAGLContext.setCurrent(previousContext)
        }
    }
}
