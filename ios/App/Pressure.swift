import SwiftUI

/// One calibration: the cuff's values, and the watch's measurement taken right after.
struct PressureSession: Codable, Identifiable, Equatable {
    var id = UUID()
    var date: Date
    var systolic: Int
    var diastolic: Int
    var afterEffort: Bool
    /// The pulse's arrival time at the wrist, in ms: the watch's median over 30 seconds.
    var pat: Double
    var spread: Double?
    var hr: Double?
}

/// The calibrations, kept on this iPhone only: they never go to Health.
@MainActor
final class PressureLog: ObservableObject {
    static let shared = PressureLog()

    /// Before a fit is tried: enough calibrations, far enough apart, and the cuff's values far
    /// enough apart for a fit to show it follows them rather than their average.
    static let needed = 5
    static let apart: TimeInterval = 2 * 3_600
    static let rangeNeeded = 10

    @Published private(set) var sessions: [PressureSession] = []
    private let url = URL.documentsDirectory.appending(path: "pressure.json")

    init() {
#if DEBUG
        if Demo.isOn {
            sessions = Self.examples
            return
        }
#endif
        sessions = (try? JSONDecoder().decode([PressureSession].self, from: Data(contentsOf: url))) ?? []
    }

    /// Those that count: each at least two hours after the one before, so they catch the
    /// pressure at different moments of the day.
    var counted: [PressureSession] {
        var kept: [PressureSession] = []
        for session in sessions.sorted(by: { $0.date < $1.date }) {
            if let last = kept.last, session.date.timeIntervalSince(last.date) < Self.apart { continue }
            kept.append(session)
        }
        return kept
    }

    /// How far apart the cuff's top numbers are, in mmHg.
    var range: Int {
        let values = counted.map(\.systolic)
        guard let low = values.min(), let high = values.max() else { return 0 }
        return high - low
    }

    var isEnough: Bool { counted.count >= Self.needed && range >= Self.rangeNeeded }

    /// When the next calibration starts to count, if it's not yet.
    var nextCounts: Date? {
        guard let last = sessions.map(\.date).max() else { return nil }
        let next = last.addingTimeInterval(Self.apart)
        return next > .now ? next : nil
    }

    func add(_ session: PressureSession) {
        sessions.insert(session, at: 0)
        save()
        remindNext()
    }

    /// A notification when the next calibration starts to count, which the watch shows too. Not
    /// at night: then the morning after, at eight.
    private func remindNext() {
        Alerts.cancel(Alerts.pressure)
        guard !isEnough, let next = nextCounts else { return }
        var at = next
        let hour = Calendar.current.component(.hour, from: at)
        if hour >= 22 || hour < 8 {
            let morning = Calendar.current.date(bySettingHour: 8, minute: 0, second: 0, of: at) ?? at
            at = morning > at ? morning : Calendar.current.date(byAdding: .day, value: 1, to: morning) ?? at
        }
        Alerts.show(
            Alerts.pressure, title: String(localized: "Blood Pressure Calibration"),
            text: String(localized: "The next one counts now: measure with your arm cuff and the watch, at rest."),
            after: max(at.timeIntervalSinceNow, 1)
        )
    }

    func remove(at offsets: IndexSet) {
        sessions.remove(atOffsets: offsets)
        save()
    }

    private func save() {
        try? JSONEncoder().encode(sessions).write(to: url, options: [.atomic, .completeFileProtection])
    }

#if DEBUG
    private static let examples = [
        PressureSession(date: .now.addingTimeInterval(-10_800), systolic: 126, diastolic: 82, afterEffort: false, pat: 281, spread: 11, hr: 74),
        PressureSession(date: .now.addingTimeInterval(-90_000), systolic: 118, diastolic: 76, afterEffort: false, pat: 301, spread: 9, hr: 66),
    ]
#endif
}

/// What the cuff said, waiting for the watch.
private struct CuffValues: Equatable {
    let systolic: Int
    let diastolic: Int
}

/// Blood pressure: the calibration against the user's own cuff. Elo shows no pressure until a fit
/// to these has proved itself.
struct PressureView: View {
    @EnvironmentObject private var companion: Companion
    @EnvironmentObject private var link: WatchLink
    @ObservedObject var readings: WatchReadings
    @ObservedObject private var log = PressureLog.shared
    @State private var systolic = ""
    @State private var diastolic = ""
    @State private var measuring: WatchReading.Kind?
    @State private var waiting: CuffValues?
    @FocusState private var typing: Bool

    private var cuff: CuffValues? {
        guard let high = Int(systolic), let low = Int(diastolic), (70...250).contains(high), (40...150).contains(low), low < high
        else { return nil }
        return CuffValues(systolic: high, diastolic: low)
    }

    private var countedText: String {
        let done = String(min(log.counted.count, PressureLog.needed))
        let needed = String(PressureLog.needed)
        return String(localized: "\(done) of \(needed)")
    }

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 12) {
                    Label("Calibration", systemImage: "heart.text.square.fill")
                        .font(.headline)
                        .foregroundStyle(Elo.attention)
                    Text("Elo learns how your pulse relates to your pressure, from your own cuff. Until it has proved itself against the cuff, it shows no pressure at all.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    HStack(spacing: 12) {
                        PressureCount(
                            title: String(localized: "Calibrations"),
                            value: countedText,
                            steps: PressureLog.needed, done: log.counted.count
                        )
                        PressureCount(
                            title: String(localized: "Cuff variation"),
                            value: "\(min(log.range, PressureLog.rangeNeeded))/\(PressureLog.rangeNeeded) mmHg",
                            steps: 2, done: log.range >= PressureLog.rangeNeeded ? 2 : log.range * 2 / PressureLog.rangeNeeded
                        )
                    }
                }
                .padding(.vertical, 4)
            }

            Section {
                TextField("Systolic (the top number)", text: $systolic)
                    .keyboardType(.numberPad)
                    .focused($typing)
                TextField("Diastolic (the bottom number)", text: $diastolic)
                    .keyboardType(.numberPad)
                    .focused($typing)
                Button {
                    typing = false
                    start()
                } label: {
                    Label("Measure on the Watch", systemImage: "applewatch.radiowaves.left.and.right")
                }
                .disabled(cuff == nil || !link.canTalk)
            } header: {
                Text("New Calibration")
            } footer: {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Sit for five minutes, measure with the cuff on the arm without the watch, type in what it says, then measure on the watch straight away. Spread them out: morning, afternoon and evening, over a few days, at least two hours apart.")
                    if let next = log.nextCounts {
                        Text("The next one counts from \(next.formatted(date: .omitted, time: .shortened)).")
                            .foregroundStyle(Elo.attention)
                        Text("Elo will remind you then, on the iPhone and the watch.")
                    }
                }
            }

            if !log.sessions.isEmpty {
                Section("Calibrations") {
                    ForEach(log.sessions) { session in
                        PressureRow(session: session)
                    }
                    .onDelete { log.remove(at: $0) }
                }
            }

            Section {} footer: {
                Text("Kept only on this iPhone, never in Health. An estimate from the watch is not a medical measurement: for decisions about your health, use the cuff.")
            }
        }
        .navigationTitle("Blood Pressure")
        .scrollDismissesKeyboard(.interactively)
        .sheet(item: $measuring, onDismiss: {
            if readings.closedOnWatch == nil { companion.closeMeasurement() }
            readings.result = nil
            waiting = nil
        }) { kind in
            MeasuringSheet(readings: readings, kind: kind)
        }
        .onChange(of: readings.result?.id) { _, _ in keep() }
    }

    private func start() {
        guard let cuff else { return }
        waiting = cuff
        if companion.measure(.pressure) { measuring = .pressure } else { waiting = nil }
    }

    /// The watch's measurement arrived: it and the cuff's values make one calibration.
    private func keep() {
        guard let cuff = waiting, let result = readings.result, result.kind == .pressure,
              let pat = result.value("pat") else { return }
        log.add(PressureSession(
            date: result.date, systolic: cuff.systolic, diastolic: cuff.diastolic,
            afterEffort: false, pat: pat, spread: result.value("spread"), hr: result.value("hr")
        ))
        waiting = nil
        systolic = ""
        diastolic = ""
    }
}

private struct PressureCount: View {
    let title: String
    let value: String
    let steps: Int
    let done: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title).font(.caption).foregroundStyle(.secondary)
            Text(value)
                .font(.title3.bold())
                .foregroundStyle(done >= steps ? Elo.confirm : .primary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            HStack(spacing: 4) {
                ForEach(0..<steps, id: \.self) { index in
                    Capsule()
                        .fill(index < done ? Elo.confirm : Color.secondary.opacity(0.25))
                        .frame(height: 4)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 14))
    }
}

private struct PressureRow: View {
    let session: PressureSession

    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: "\(session.systolic)/\(session.diastolic) mmHg").font(.body.weight(.semibold))
                Text(session.date, format: .dateTime.day().month().hour().minute())
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                Text(verbatim: "\(Int(session.pat)) ms").font(.body.monospacedDigit())
                Text(verbatim: session.hr.map { "\(Int($0)) bpm" } ?? "")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }
}
