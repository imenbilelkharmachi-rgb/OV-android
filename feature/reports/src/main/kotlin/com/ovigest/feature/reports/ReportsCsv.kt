package com.ovigest.feature.reports

import com.ovigest.core.domain.model.Alert
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Partner
import java.time.LocalDate
import java.util.Locale

/**
 * Noyau PUR de génération CSV (testé JVM, pattern SettingsLogic / EconomicsPlanning).
 * Aucune I/O : le ViewModel écrit dans PrivateStorage.reportsDir.
 *
 * Format : RFC 4180, séparateur ';' (Excel français/Maghreb), CRLF, BOM UTF-8 ajouté
 * à l'écriture. Dates ISO-8601, nombres invariants (Locale.ROOT) : les montants gardent
 * leur valeur numérique et leur devise d'origine (aucune conversion inventée).
 * Les suppressions logiques (deletedAt) sont exclues : un rapport reflète le cheptel actif.
 */
internal object ReportsCsv {

    private const val SEP = ';'

    /** Échappement RFC 4180 : guillemets si le champ contient séparateur, guillemet ou saut de ligne. */
    fun escape(field: String?): String {
        val v = field ?: return ""
        return if (v.any { it == SEP || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + v.replace("\"", "\"\"") + "\""
        } else {
            v
        }
    }

    fun rows(header: List<String>, data: List<List<String?>>): String = buildString {
        append(header.joinToString(SEP.toString()) { escape(it) })
        append("\r\n")
        data.forEach { row ->
            append(row.joinToString(SEP.toString()) { escape(it) })
            append("\r\n")
        }
    }

    fun animals(animals: List<Animal>, breeds: List<Breed>, lots: List<Lot>): String {
        val breedNames = breeds.associate { it.id to it.name }
        val lotNames = lots.associate { it.id to it.name }
        return rows(
            listOf(
                "code_interne", "boucle", "sexe", "categorie", "statut",
                "race", "lot", "date_naissance", "poids_naissance_kg", "notes",
            ),
            animals.filter { it.deletedAt == null }.sortedBy { it.internalCode }.map { a ->
                listOf(
                    a.internalCode, a.earTag, a.sex.name, a.category.name, a.lifeStatus.name,
                    a.breedId?.let { breedNames[it] }, a.lotId?.let { lotNames[it] },
                    a.birthDate?.toString(), a.birthWeightKg?.let { num(it) }, a.notes,
                )
            },
        )
    }

    fun transactions(transactions: List<FinancialTransaction>, partners: List<Partner>): String {
        val partnerNames = partners.associate { it.id to it.name }
        return rows(
            listOf(
                "date", "type", "categorie", "montant", "devise",
                "libelle", "partenaire", "moyen_paiement", "notes",
            ),
            transactions.filter { it.deletedAt == null }.sortedBy { it.transactionDate }.map { t ->
                listOf(
                    t.transactionDate.toString(), t.type.name, t.category.name, num(t.amount), t.currency,
                    t.label, t.partnerId?.let { partnerNames[it] }, t.paymentMethod, t.notes,
                )
            },
        )
    }

    fun alerts(alerts: List<Alert>): String = rows(
        listOf("domaine", "gravite", "titre", "message", "echeance", "animal_id"),
        alerts.sortedBy { it.dueDate ?: LocalDate.MAX }.map { a ->
            listOf(a.domain.name, a.severity.name, a.title, a.message, a.dueDate?.toString(), a.animalId)
        },
    )

    fun fileName(prefix: String, date: LocalDate): String = "${prefix}_$date.csv"

    /** Nombre invariant, décimales utiles seulement (1250.500 → 1250.5 ; 12.000 → 12). */
    private fun num(v: Double): String =
        String.format(Locale.ROOT, "%.3f", v).trimEnd('0').trimEnd('.')
}