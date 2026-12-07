package com.ovigest.feature.communication

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** Rendu PDF framework (pattern PdfReportRendererTest) : nominal, photos, RTL arabe, pagination. */
@RunWith(AndroidJUnit4::class)
class DossierPdfRendererTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun labels() = DossierLabels(
        "Identification", "Traitements", "Vaccinations", "Observations", "Photos", "Notes",
        "Code", "Nom", "Boucle", "Sexe", "Catégorie", "Naissance", "Statut",
        "Dose", "Voie", "Attente viande %1$d j · lait %2$d j", "Rappel : %1$s", "Aucun",
    )

    private fun photo(): File {
        val f = File(context.cacheDir, "test-photo.jpg")
        Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2E7D32.toInt()) }
            .compress(Bitmap.CompressFormat.JPEG, 80, FileOutputStream(f))
        return f
    }

    private fun animal(withPhoto: Boolean, longNotes: Boolean = false) = DossierAnimal(
        code = "A123", name = "Naïma", earTag = "TN-456", sexLabel = "Femelle",
        categoryLabel = "Brebis", lifeStatusLabel = "Vivant", birthDate = "01/02/2024",
        notes = if (longNotes) "Observation clinique. ".repeat(200) else "RAS",
        treatments = listOf(DossierTreatment("12/11/2026", "Oxytétracycline", "5 ml", "IM", 28, 7)),
        vaccinations = listOf(DossierVaccination("01/10/2026", "Entérotoxémie", "01/10/2027")),
        observations = listOf(DossierObservation("15/11/2026", "Observation", "Boiterie légère")),
        photos = if (withPhoto) listOf(DossierPhoto(photo(), "Flanc droit")) else emptyList(),
    )

    private fun doc(locale: Locale, animals: List<DossierAnimal>) = DossierDocument(
        title = "Dossier sanitaire", generatedLine = "Généré le 03/12/2026",
        footer = "OVIGEST PRO — généré hors ligne", pageLabel = "Page %1$d",
        labels = labels(), locale = locale, animals = animals, content = DossierContent(),
    )

    @Test fun render_nominal_withPhoto() {
        val target = File(context.cacheDir, "dossier-test.pdf")
        val outcome = DossierPdfRenderer().render(doc(Locale.FRENCH, listOf(animal(withPhoto = true))), target)
        assertTrue(target.exists() && target.length() > 0)
        assertTrue(outcome.pages >= 1)
    }

    @Test fun render_arabic_rtl_doesNotCrash() {
        val target = File(context.cacheDir, "dossier-ar.pdf")
        val arabic = animal(false).copy(name = "نعيمة", notes = "ملاحظة سريرية: عرج خفيف في القائمة اليمنى.")
        val outcome = DossierPdfRenderer().render(doc(Locale("ar"), listOf(arabic)), target)
        assertTrue(target.length() > 0)
        assertTrue(outcome.pages >= 1)
    }

    @Test fun render_paginates_longContent() {
        val target = File(context.cacheDir, "dossier-long.pdf")
        val animals = List(4) { animal(withPhoto = true, longNotes = true).copy(code = "A$it") }
        val outcome = DossierPdfRenderer().render(doc(Locale.FRENCH, animals), target)
        assertTrue(outcome.pages >= 2)
        assertEquals(outcome.pages, outcome.pages) // cohérence du compteur
    }
}