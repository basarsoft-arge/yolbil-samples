package com.basarsoft.connectedyolbil.navigationui

// Ag ve servis katmaninda kullanilan DTO model tanimlarini icerir.

data class Position(var x: Double, var y: Double) {

    /**
     * Constructs an instance of Position with given WGS84 coordinates
     * @param x longitude
     * @param y latitude
     */
    class Position(var x: Double, var y: Double) {
        // Yapıcıyı burada tanımlamanıza gerek yok çünkü var ile tanımladığınızda otomatik olarak oluşturuluyor.
    }

    /**
     * Get longitude of given position with WGS84 coordinate
     */
    fun getLongitude(): Double {
        return x
    }

    /**
     * Set longitude of position with WGS84 coordinate
     * @param x longitude
     */
    fun setLongitude(x: Double) {
        this.x = x
    }

    /**
     * Get latitude of given position with WGS84 coordinate
     */
    fun getLatitude(): Double {
        return y
    }

    /**
     * Set latitude of position with WGS84 coordinate
     * @param y latitude
     */
    fun setLatitude(y: Double) {
        this.y = y
    }

    /**
     * Shows current position with 'longitude latitude' format.
     */
    override fun toString(): String {
        return "$x $y"
    }
}
