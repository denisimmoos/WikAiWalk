package app.wikaiwalk.core.wiki

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The descriptions are like those in Wikipedia. */
class BroadPlacesTest {
    private fun broad(language: String, description: String?, type: String? = null) =
        assertTrue(isBroadPlace(language, type, description), "$description")

    private fun sight(language: String, description: String?, type: String? = null) =
        assertFalse(isBroadPlace(language, type, description), "$description")

    @Test
    fun `towns, regions and battles are broad`() {
        broad("en", "Municipality in Upper Austria, Austria")
        broad("en", "Largest city in Tuscany, Italy", "city")
        broad("en", "District in Austria")
        broad("en", "1632 battle of the Thirty Years' War")
        broad("en", "Former province of Tuscany, Italy", "adm2nd")
        broad("de", "Marktgemeinde im Bezirk Gmunden, Oberösterreich", "city")
        broad("de", "Schweizer Stadt und Hauptort des Kantons Luzern", "city")
        broad("de", "Stadt am Bodensee im Landkreis Konstanz, Baden-Württemberg", "city")
        broad("de", "Gemeinde auf der Insel Rügen", "city")
        broad("it", "comune dell'Umbria")
        broad("fr", "commune française du département de l'Eure")
        broad("it", "comune italiano, capoluogo della Toscana")
        broad("es", "ciudad y municipio de España")
    }

    @Test
    fun `sights are not, whatever town they stand in`() {
        sight("en", "Church in the city of Florence", "landmark")
        sight("en", "City square in Florence, Italy", "landmark")
        sight("en", "Roman Catholic former parish church then oratory in Tuscany, Italy", "landmark")
        // The author marked this church as a city.
        sight("de", "Kirchengebäude in Hallstatt", "city")
        sight("de", "Historische Holzbrücke über die Reuss in der Stadt Luzern, Schweiz", "building")
        sight("de", "Turm der Museggmauer in der Stadt Luzern")
        sight("de", "abgegangene Burg bei Hallstatt", "building")
        sight("fr", "église située dans la commune de Giverny")
        sight("en", null)
    }

    @Test
    fun `without words the type decides`() {
        broad("ja", "日本の京都府にある市", "city")
        broad("de", null, "event")
        sight("ja", "京都市にある寺院", "landmark")
    }
}
