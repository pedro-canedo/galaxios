import Foundation
import WidgetKit

/// A measurement from Galaxios Health, Samsung's sensors on the watch.
struct WatchReading: Identifiable, Codable, Equatable {
    enum Kind: String, Codable, CaseIterable, Identifiable {
        case heart, oxygen, skin, hrv, body, ecg, breathe, night, sweat, pressure
        var id: String { rawValue }

        /// Started on the watch or from here; the others come by themselves.
        var isMeasured: Bool { self != .night && self != .sweat && self != .pressure }

        var title: String {
            switch self {
            case .heart: String(localized: "Heart Rate")
            case .oxygen: String(localized: "Blood Oxygen")
            case .skin: String(localized: "Skin Temperature")
            case .hrv: String(localized: "Stress and HRV")
            case .body: String(localized: "Body Composition")
            case .ecg: String(localized: "ECG")
            case .breathe: String(localized: "Breathe")
            case .night: String(localized: "Overnight")
            case .sweat: String(localized: "Sweat Loss")
            case .pressure: String(localized: "Blood Pressure")
            }
        }

        var symbol: String {
            switch self {
            case .heart: "heart.fill"
            case .oxygen: "drop.fill"
            case .skin: "thermometer.medium"
            case .hrv: "waveform.path.ecg"
            case .body: "figure.arms.open"
            case .ecg: "bolt.heart.fill"
            case .breathe: "wind"
            case .night: "bed.double.fill"
            case .sweat: "drop.triangle.fill"
            case .pressure: "heart.text.square.fill"
            }
        }

        /// What to do on the watch while it measures.
        var how: String {
            switch self {
            case .heart: String(localized: "Keep still until it finds your pulse, about 20 seconds.")
            case .oxygen: String(localized: "Rest your arm on a table and keep still for 30 seconds.")
            case .skin: String(localized: "Wear the watch snugly for a few seconds.")
            case .hrv: String(localized: "Sit still and breathe normally. It measures for a minute once it finds your pulse.")
            case .body: String(localized: "Touch the watch's two keys with your middle and ring fingers, arms away from your body.")
            case .ecg: String(localized: "Rest your arm on a table and a fingertip of the other hand on the top key for 30 seconds.")
            case .breathe: String(localized: "Breathe in as the circle grows, and out as it shrinks.")
            case .night: String(localized: "Measured while you sleep.")
            case .sweat: String(localized: "Estimated during runs the watch records.")
            case .pressure: String(localized: "Rest your arm on a table and a fingertip of the other hand on the top key for 30 seconds.")
            }
        }
    }

    let id: String
    let kind: Kind
    let date: Date
    let values: [String: Double]
    /// Overnight: [time, SDNN, heart rate] every five minutes the body was still.
    var windows: [[Double]]?
    /// Overnight: [time, °C] every five minutes.
    var temps: [[Double]]?
    /// ECG: the PDF's name in Documents/ECG.
    var pdf: String?
    /// ECG: the trace as it came, microvolts as 16-bit numbers. Not kept: the PDF has it.
    var trace: Data?

    private enum CodingKeys: String, CodingKey { case id, kind, date, values, windows, temps, pdf }

    init?(_ json: [String: Any]) {
        guard let id = json["id"] as? String, let kind = (json["kind"] as? String).flatMap(Kind.init),
              let at = json["at"] as? Double else { return nil }
        self.id = id
        self.kind = kind
        date = Date(timeIntervalSince1970: at)
        var values: [String: Double] = [:]
        for (key, value) in json where !["t", "id", "kind", "at"].contains(key) {
            if let number = value as? NSNumber { values[key] = number.doubleValue }
        }
        self.values = values
        func rows(_ key: String) -> [[Double]]? {
            (json[key] as? [Any])?.compactMap { row in (row as? [Any])?.compactMap { ($0 as? NSNumber)?.doubleValue } }
        }
        windows = rows("windows")
        temps = rows("temps")
        trace = (json["trace"] as? String).flatMap { Data(base64Encoded: $0) }
    }

    func value(_ key: String) -> Double? { values[key] }

    /// Galaxios's own estimate, from how much the heartbeat varies at rest. Samsung's stress
    /// score stays inside Samsung Health.
    var stress: String? {
        guard let rmssd = value("rmssd") else { return nil }
        return rmssd >= 40 ? "Low" : rmssd >= 20 ? "Medium" : "High"
    }

    /// [stress], in words.
    var stressText: String? {
        switch stress {
        case "Low": String(localized: "Low stress")
        case "Medium": String(localized: "Medium stress")
        case "High": String(localized: "High stress")
        default: nil
        }
    }

    /// For charts: the number the headline shows.
    var number: Double? {
        switch kind {
        case .heart, .ecg: value("hr")
        case .oxygen: value("spo2")
        case .skin: value("temp")
        case .hrv, .night: value("sdnn") ?? value("temp")
        case .body: value("fat")
        case .breathe: value("minutes")
        case .sweat: value("ml")
        case .pressure: value("pat")
        }
    }

    var unit: String {
        switch kind {
        case .heart, .ecg: "bpm"
        case .oxygen, .body: "%"
        case .skin: "°C"
        case .hrv, .night: value("sdnn") != nil ? "ms" : "°C"
        case .breathe: "min"
        case .sweat: "ml"
        case .pressure: "ms"
        }
    }

    var headline: String {
        switch kind {
        case .heart: "\(Int(value("hr") ?? 0)) bpm"
        case .oxygen: "\(Int(value("spo2") ?? 0))%"
        case .skin: Self.celsius(value("temp") ?? 0)
        case .hrv: stressText ?? "–"
        case .body: String(localized: "\(((value("fat") ?? 0) / 100).formatted(.percent.precision(.fractionLength(1)))) body fat")
        case .ecg: value("hr").map { "\(Int($0)) bpm" } ?? String(localized: "Recorded")
        case .breathe: "\(Int(value("minutes") ?? 1)) min"
        case .night: value("sdnn").map { String(localized: "HRV \(String(Int($0))) ms") } ?? value("temp").map(Self.celsius) ?? "–"
        case .sweat: "\(Int(value("ml") ?? 0)) ml"
        case .pressure: "\(Int(value("pat") ?? 0)) ms"
        }
    }

    var detail: String? {
        switch kind {
        case .oxygen: value("hr").map { "\(Int($0)) bpm" }
        case .hrv: value("sdnn").map { String(localized: "HRV \(String(Int($0))) ms") + (value("hr").map { ", \(Int($0)) bpm" } ?? "") }
        case .body:
            [value("muscle").map { String(localized: "muscle \(Self.kilos($0))") }, value("water").map { String(localized: "water \(String(Int($0))) l") }]
                .compactMap { $0 }.joined(separator: ", ").nilIfEmpty
        case .ecg: String(localized: "30 seconds, one lead")
        case .breathe:
            [value("hr").map { "\(Int($0)) bpm" }, stressText.map { String(localized: "\($0) after") }]
                .compactMap { $0 }.joined(separator: ", ").nilIfEmpty
        case .night:
            [value("hr").map { String(localized: "lowest \(String(Int($0))) bpm") }, value("sdnn") != nil ? value("temp").map { String(localized: "wrist \(Self.celsius($0))") } : nil,
             value("hours").map { $0.formatted(.number.precision(.fractionLength(1))) + " h" }]
                .compactMap { $0 }.joined(separator: ", ").nilIfEmpty
        case .sweat: String(localized: "during your run")
        case .pressure: String(localized: "Pulse arrival, for the calibration")
        default: nil
        }
    }

    static func celsius(_ value: Double) -> String {
        Measurement(value: value, unit: UnitTemperature.celsius)
            .formatted(.measurement(width: .abbreviated, usage: .person, numberFormatStyle: .number.precision(.fractionLength(1))))
    }

    private static func kilos(_ value: Double) -> String {
        Measurement(value: value, unit: UnitMass.kilograms)
            .formatted(.measurement(width: .abbreviated, usage: .personWeight, numberFormatStyle: .number.precision(.fractionLength(1))))
    }
}

private extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}

/// Overnight tracking on the watch, as Galaxios Health has it. Minutes since midnight.
struct NightSettings: Equatable {
    var on: Bool
    var start: Int
    var end: Int

    init?(_ json: [String: Any]?) {
        guard let json, let on = json["on"] as? Bool else { return nil }
        self.on = on
        start = json["start"] as? Int ?? 23 * 60
        end = json["end"] as? Int ?? 7 * 60
    }

    var json: [String: Any] { ["on": on, "start": start, "end": end] }
}

/// Every reading, newest first, kept on the iPhone.
@MainActor
final class WatchReadings: ObservableObject {
    @Published private(set) var history: [WatchReading] = []
    /// Asked for on the iPhone, until the watch takes it up.
    @Published var asked: WatchReading.Kind?
    /// Why the watch couldn't, when it couldn't.
    @Published var problem: String?
    /// When it was asked for: any reading of that kind since then is its result.
    @Published var askedAt: Date?
    /// The watch has the measurement on screen.
    @Published var isOpenOnWatch = false
    /// The measurement was closed on the watch: the iPhone's screen closes too.
    @Published var closedOnWatch: WatchReading.Kind?
    /// What the measurement asked for here came back with, until it's been seen.
    @Published var result: WatchReading?

    private static let key = "watchReadings"
    private static let kept = 600

    init() {
        #if DEBUG
        if Demo.isOn {
            let now = Date.now.timeIntervalSince1970
            let demo: [[String: Any]] = [
                ["kind": "heart", "at": now - 1_800, "hr": 68],
                ["kind": "night", "at": now - 3_000, "hours": 7.2, "sdnn": 48, "hr": 52, "temp": 34.6],
                ["kind": "oxygen", "at": now - 7_200, "spo2": 97, "hr": 66],
                ["kind": "hrv", "at": now - 10_800, "rmssd": 42, "sdnn": 51, "hr": 64],
                ["kind": "ecg", "at": now - 86_400, "hr": 67],
                ["kind": "body", "at": now - 90_000, "fat": 24.6, "muscle": 34.1, "weight": 78],
                ["kind": "skin", "at": now - 100_000, "temp": 34.2],
            ]
            history = demo.enumerated().compactMap { index, json in
                WatchReading(json.merging(["id": "demo\(index)"]) { $1 })
            }
            return
        }
        #endif
        if let data = UserDefaults.standard.data(forKey: Self.key),
           let saved = try? JSONDecoder().decode([WatchReading].self, from: data) {
            history = saved.sorted { $0.date > $1.date }
        }
    }

    var latest: [WatchReading.Kind: WatchReading] {
        var latest: [WatchReading.Kind: WatchReading] = [:]
        for reading in history where latest[reading.kind] == nil { latest[reading.kind] = reading }
        return latest
    }

    func all(_ kind: WatchReading.Kind) -> [WatchReading] { history.filter { $0.kind == kind } }

    /// The reading of [kind] that came in since it was asked for, if any. The watch's clock may
    /// run a little apart from the iPhone's, hence the margin.
    func answer(to kind: WatchReading.Kind) -> WatchReading? {
        if let result, result.kind == kind { return result }
        guard let askedAt else { return nil }
        return history.first { $0.kind == kind && $0.date >= askedAt.addingTimeInterval(-10) }
    }

    /// Still waiting for [kind] from the watch.
    func isWaiting(for kind: WatchReading.Kind) -> Bool { asked == kind && answer(to: kind) == nil }

    func add(_ reading: WatchReading) {
        var reading = reading
        reading.trace = nil
        history.removeAll { $0.id == reading.id }
        history.append(reading)
        history.sort { $0.date > $1.date }
        if history.count > Self.kept { history.removeLast(history.count - Self.kept) }
        if asked == reading.kind || (askedAt.map { reading.date >= $0.addingTimeInterval(-10) } ?? false) {
            if asked == reading.kind { asked = nil }
            result = reading
        }
        if let data = try? JSONEncoder().encode(history) {
            UserDefaults.standard.set(data, forKey: Self.key)
        }
        ReadingsSnapshot(items: latest.values.sorted { $0.date > $1.date }.map {
            .init(kind: $0.kind.rawValue, title: $0.kind.title, headline: $0.headline, symbol: $0.kind.symbol, date: $0.date)
        }).save()
        WidgetCenter.shared.reloadTimelines(ofKind: ReadingsSnapshot.widgetKind)
    }

    func remove(_ reading: WatchReading) {
        history.removeAll { $0.id == reading.id }
        if let data = try? JSONEncoder().encode(history) {
            UserDefaults.standard.set(data, forKey: Self.key)
        }
        if let pdf = reading.pdf { try? FileManager.default.removeItem(at: EcgPDF.folder.appending(path: pdf)) }
    }
}
