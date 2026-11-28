package com.yourapp.hiddencam.data

import com.yourapp.hiddencam.fusion.BaselineKeys
import com.yourapp.hiddencam.fusion.ReportData
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object ScanPersistence {
    fun report(report: ReportData, name: String = "Room scan"): ReportEntity = ReportEntity(
        id = UUID.randomUUID().toString(),
        name = name,
        timestamp = report.timestamp,
        score = report.score,
        level = report.level.name,
        json = encodeReport(report),
    )

    fun baseline(placeName: String, report: ReportData, createdAt: Long = System.currentTimeMillis()) =
        BaselineEntity(
            id = UUID.randomUUID().toString(),
            placeName = placeName,
            createdAt = createdAt,
            keysJson = JSONArray(BaselineKeys.fromFindings(report.findings).toList()).toString(),
        )

    fun baselineKeys(baseline: BaselineEntity): Set<String> {
        val keys = JSONArray(baseline.keysJson)
        return List(keys.length()) { keys.getString(it) }.toSet()
    }

    private fun encodeReport(report: ReportData): String {
        val findings = JSONArray()
        report.findings.forEach { finding ->
            findings.put(
                JSONObject()
                    .put("id", finding.id)
                    .put("type", finding.type.name)
                    .put("title", finding.title)
                    .put("detail", finding.detail)
                    .put("weight", finding.weight)
                    .put("strong", finding.strong)
                    .put("dismissed", finding.dismissed)
                    .put("photoPath", finding.photoPath)
                    .put("baselineKey", finding.baselineKey),
            )
        }
        val coverage = JSONObject()
            .put("wifi", report.coverage.wifi.name)
            .put("ble", report.coverage.ble.name)
            .put("lan", report.coverage.lan.name)
            .put("glint", report.coverage.glint.name)
            .put("ir", report.coverage.ir.name)
            .put("checklist", report.coverage.checklist.name)
        val notes = JSONObject()
        report.notes.forEach { (key, value) -> notes.put(key, value) }
        return JSONObject()
            .put("startedAt", report.startedAt)
            .put("score", report.score)
            .put("level", report.level.name)
            .put("coverage", coverage)
            .put("notes", notes)
            .put("findings", findings)
            .toString()
    }
}
