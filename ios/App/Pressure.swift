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

    /// Before a fit is tried: enough at rest, and enough after effort to see pressure move.
    static let atRestNeeded = 3
    static let afterEffortNeeded = 2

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

    var atRest: Int { sessions.filter { !$0.afterEffort }.count }
    var afterEffort: Int { sessions.filter(\.afterEffort).count }
    var isEnough: Bool { atRest >= Self.atRestNeeded && afterEffort >= Self.afterEffortNeeded }

    func add(_ session: PressureSession) {
        sessions.insert(session, at: 0)
        save()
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
        PressureSession(date: .now.addingTimeInterval(-3_600), systolic: 132, diastolic: 84, afterEffort: true, pat: 268, spread: 11, hr: 96),
        PressureSession(date: .now.addingTimeInterval(-90_000), systolic: 118, diastolic: 76, afterEffort: false, pat: 301, spread: 9, hr: 66),
    ]
#endif
}

/// What the cuff said, waiting for the watch.
private struct CuffValues: Equatable {
    let systolic: Int
    let diastolic: Int
    let afterEffort: Bool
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
    @State private var afterEffort = false
    @State private var measuring: WatchReading.Kind?
    @State private var waiting: CuffValues?
    @FocusState private var typing: Bool

    private var cuff: CuffValues? {
        guard let high = Int(systolic), let low = Int(diastolic), (70...250).contains(high), (40...150).contains(low), low < high
        else { return nil }
        return CuffValues(systolic: high, diastolic: low, afterEffort: afterEffort)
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
                        PressureCount(title: String(localized: "At rest"), done: log.atRest, needed: PressureLog.atRestNeeded)
                        PressureCount(title: String(localized: "After effort"), done: log.afterEffort, needed: PressureLog.afterEffortNeeded)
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
                Toggle("After effort", isOn: $afterEffort)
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
                Text("Sit for five minutes, measure with the cuff on the arm without the watch, type in what it says, then measure on the watch straight away. For after effort, climb stairs or walk briskly for two or three minutes first, and measure both as soon as you sit.")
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
            date: result.date, systolic: cuff.systolic, diastolic: cuff.diastolic, afterEffort: cuff.afterEffort,
            pat: pat, spread: result.value("spread"), hr: result.value("hr")
        ))
        waiting = nil
        systolic = ""
        diastolic = ""
        afterEffort = false
    }
}

private struct PressureCount: View {
    let title: String
    let done: Int
    let needed: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title).font(.caption).foregroundStyle(.secondary)
            Text("\(String(min(done, needed))) of \(String(needed))")
                .font(.title3.bold())
                .foregroundStyle(done >= needed ? Elo.confirm : .primary)
            HStack(spacing: 4) {
                ForEach(0..<needed, id: \.self) { index in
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
                Text(session.afterEffort ? String(localized: "After effort") : String(localized: "At rest"))
                    .font(.caption)
                    .foregroundStyle(session.afterEffort ? Elo.attention : .secondary)
            }
        }
    }
}
