import Charts
import QuickLook
import SwiftUI

/// Samsung's sensors on the watch, started from the iPhone, and what they measured.
struct MeasureView: View {
    @EnvironmentObject private var companion: Companion
    @EnvironmentObject private var link: WatchLink
    @ObservedObject var readings: WatchReadings
    @State private var measuring: WatchReading.Kind?

    var body: some View {
        List {
            if let problem = readings.problem {
                Section { Label(problem, systemImage: "exclamationmark.triangle.fill").foregroundStyle(Elo.attention) }
            }
            ForEach(WatchReading.Kind.allCases.filter(\.isMeasured)) { kind in
                Section {
                    row(kind)
                } footer: {
                    if readings.asked == kind { Text("On the watch: \(kind.how)") }
                }
            }
            Section {
                NavigationLink { PressureView(readings: readings) } label: {
                    Label { Text("Blood Pressure") } icon: {
                        Image(systemName: "heart.text.square.fill").foregroundStyle(Elo.attention)
                    }
                }
            } footer: {
                Text("Calibrated with your own arm cuff. No value is shown until it has proved itself.")
            }
            NightSection(readings: readings)
            if readings.latest[.sweat] != nil {
                Section { NavigationLink { ReadingHistoryView(kind: .sweat, readings: readings) } label: { summary(.sweat) } }
            }
            Section {} footer: {
                Text("Measured with Samsung's sensors by Elo Health on the watch, and saved to Health, except skin temperature and sweat loss, which Health has no place for, and ECGs, which it takes only from Apple Watch: those are PDFs in Files › Elo › ECG. Stress is Elo's own estimate from heart rate variability. For fitness, not for medical use.")
            }
        }
        .listSectionSpacing(.compact)
        .navigationTitle("Measurements")
        .sheet(item: $measuring, onDismiss: {
            // Closed here (Done, Cancel or a swipe), unless the watch closed it first
            if readings.closedOnWatch == nil { companion.closeMeasurement() }
            readings.result = nil
        }) { kind in
            MeasuringSheet(readings: readings, kind: kind)
        }
    }

    private func start(_ kind: WatchReading.Kind, minutes: Int = 0) {
        if companion.measure(kind, minutes: minutes) { measuring = kind }
    }

    private func row(_ kind: WatchReading.Kind) -> some View {
        HStack(alignment: .firstTextBaseline) {
            NavigationLink { ReadingHistoryView(kind: kind, readings: readings) } label: { summary(kind) }
            if readings.isWaiting(for: kind) {
                Button { measuring = kind } label: { ProgressView() }
            } else if kind == .breathe {
                Menu("Start") {
                    ForEach([1, 3, 5], id: \.self) { minutes in
                        Button("^[\(minutes) minute](inflect: true)") { start(.breathe, minutes: minutes) }
                    }
                }
                .buttonStyle(.bordered)
                .tint(kind.color)
                .disabled(!link.canTalk)
            } else {
                Button("Measure") { start(kind) }
                    .buttonStyle(.bordered)
                    .tint(kind.color)
                    .disabled(!link.canTalk)
            }
        }
    }

    @ViewBuilder
    private func summary(_ kind: WatchReading.Kind) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Label(kind.title, systemImage: kind.symbol)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(kind.color)
            if let reading = readings.latest[kind] {
                Text(reading.headline).font(.title2.weight(.semibold))
                Text([reading.detail, reading.date.formatted(.relative(presentation: .named))]
                    .compactMap { $0 }.joined(separator: " · "))
                    .font(.footnote).foregroundStyle(.secondary)
            } else {
                Text("Not measured yet").font(.footnote).foregroundStyle(.secondary)
            }
        }
    }
}

/// While the watch measures: what is happening, with something alive to look at, then the result.
struct MeasuringSheet: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var readings: WatchReadings
    let kind: WatchReading.Kind
    @State private var waitedLong = false

    var body: some View {
        let result = readings.answer(to: kind)
        VStack(spacing: 20) {
            MeasureAnimation(kind: kind, isDone: result != nil, failed: readings.problem != nil)
                .frame(width: 200, height: 200)
                .padding(.top, 28)
            if let result {
                VStack(spacing: 6) {
                    Text(result.headline)
                        .font(.system(size: 44, weight: .bold, design: .rounded))
                        .contentTransition(.numericText())
                    if let detail = result.detail {
                        Text(detail).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
                    }
                }
                .transition(.scale(scale: 0.8).combined(with: .opacity))
            } else if let problem = readings.problem {
                Text(problem).font(.headline).foregroundStyle(Elo.attention).multilineTextAlignment(.center)
            } else {
                VStack(spacing: 8) {
                    Text(kind.title).font(.title2.bold())
                    Text(kind.how).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
                }
                .transition(.opacity)
            }
            VStack(alignment: .leading, spacing: 12) {
                MeasureStep(title: String(localized: "Sent to the watch"), state: .done)
                MeasureStep(
                    title: readings.isOpenOnWatch || result != nil ? String(localized: "Open on the watch")
                        : waitedLong ? String(localized: "Tap the notification on the watch to start")
                        : String(localized: "Opening on the watch…"),
                    state: readings.isOpenOnWatch || result != nil ? .done : .active
                )
                MeasureStep(
                    title: result != nil ? String(localized: "Saved") : String(localized: "Measuring"),
                    state: result != nil ? .done : readings.isOpenOnWatch ? .active : .waiting
                )
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .card()
            Spacer(minLength: 0)
            Button {
                dismiss()
            } label: {
                if result != nil { Text("Done") } else { Text("Cancel") }
            }
            .buttonStyle(.eloProminent)
        }
        .padding(.horizontal, 24)
        .padding(.bottom, 16)
        .background(Color(.systemGroupedBackground))
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .animation(.spring(response: 0.5, dampingFraction: 0.8), value: result?.id)
        .animation(.smooth, value: readings.isOpenOnWatch)
        .animation(.smooth, value: waitedLong)
        .sensoryFeedback(.success, trigger: result?.id)
        .onChange(of: readings.closedOnWatch) { _, closed in
            if closed == kind { dismiss() }
        }
        .onChange(of: result?.id) { _, id in
            // Done: nothing is pending any more, on this screen or in the list
            if id != nil, readings.asked == kind { readings.asked = nil }
        }
        .task {
            try? await Task.sleep(for: .seconds(6))
            waitedLong = true
        }
    }
}

private struct MeasureStep: View {
    enum Phase { case done, active, waiting }
    let title: String
    let state: Phase

    var body: some View {
        HStack(spacing: 12) {
            Group {
                switch state {
                case .done:
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(Elo.confirm)
                        .transition(.scale.combined(with: .opacity))
                case .active:
                    ProgressView()
                case .waiting:
                    Image(systemName: "circle.dashed").foregroundStyle(.tertiary)
                }
            }
            .font(.title3)
            .frame(width: 26, height: 26)
            Text(title)
                .font(.subheadline.weight(state == .waiting ? .regular : .semibold))
                .foregroundStyle(state == .waiting ? Color.secondary : Color.primary)
                .contentTransition(.opacity)
        }
    }
}

/// Rings that spread from the sensor while it reads, a breath that grows and shrinks, and a tick at the end.
private struct MeasureAnimation: View {
    let kind: WatchReading.Kind
    let isDone: Bool
    let failed: Bool
    @State private var isRunning = false

    var body: some View {
        ZStack {
            if !isDone && !failed {
                if kind == .breathe {
                    Circle()
                        .fill(kind.color.opacity(0.18))
                        .scaleEffect(isRunning ? 1 : 0.5)
                        .animation(.easeInOut(duration: 4).repeatForever(autoreverses: true), value: isRunning)
                    Circle()
                        .fill(kind.color.opacity(0.3))
                        .scaleEffect(isRunning ? 0.78 : 0.42)
                        .animation(.easeInOut(duration: 4).repeatForever(autoreverses: true).delay(0.2), value: isRunning)
                } else {
                    ForEach(0..<3, id: \.self) { ring in
                        Circle()
                            .stroke(kind.color.opacity(0.55), lineWidth: 2)
                            .scaleEffect(isRunning ? 1 : 0.42)
                            .opacity(isRunning ? 0 : 0.9)
                            .animation(
                                .easeOut(duration: 2.4).repeatForever(autoreverses: false).delay(Double(ring) * 0.8),
                                value: isRunning
                            )
                    }
                    Circle()
                        .trim(from: 0, to: 0.3)
                        .stroke(
                            AngularGradient(colors: [kind.color.opacity(0), kind.color], center: .center),
                            style: StrokeStyle(lineWidth: 6, lineCap: .round)
                        )
                        .rotationEffect(.degrees(isRunning ? 360 : 0))
                        .animation(.linear(duration: 1.4).repeatForever(autoreverses: false), value: isRunning)
                        .padding(30)
                }
            }
            Circle()
                .fill((failed ? Elo.attention : isDone ? Elo.confirm : kind.color).opacity(0.16))
                .padding(50)
            Image(systemName: failed ? "exclamationmark.triangle.fill" : isDone ? "checkmark" : kind.symbol)
                .font(.system(size: 46, weight: .semibold))
                .foregroundStyle(failed ? Elo.attention : isDone ? Elo.confirm : kind.color)
                .contentTransition(.symbolEffect(.replace))
                .symbolEffect(.pulse, isActive: !isDone && !failed)
        }
        .onAppear { isRunning = true }
    }
}

/// Overnight HRV and wrist temperature: on or off, and when.
private struct NightSection: View {
    @EnvironmentObject private var companion: Companion
    @EnvironmentObject private var link: WatchLink
    @ObservedObject var readings: WatchReadings

    var body: some View {
        Section {
            if let night = companion.night {
                Toggle(isOn: binding(night, \.on)) {
                    Label("Overnight HRV and Temperature", systemImage: WatchReading.Kind.night.symbol)
                }
                if night.on {
                    DatePicker("Bedtime", selection: time(night, \.start), displayedComponents: .hourAndMinute)
                    DatePicker("Wake Up", selection: time(night, \.end), displayedComponents: .hourAndMinute)
                }
            } else {
                Label(
                    companion.hasHealthApp ? "Waiting for the watch…" : "Needs a newer Elo Health on the watch",
                    systemImage: WatchReading.Kind.night.symbol
                )
                .foregroundStyle(.secondary)
            }
            if readings.latest[.night] != nil {
                NavigationLink { ReadingHistoryView(kind: .night, readings: readings) } label: {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Last Night").font(.subheadline.weight(.semibold)).foregroundStyle(WatchReading.Kind.night.color)
                        if let last = readings.latest[.night] {
                            Text(last.headline).font(.title2.weight(.semibold))
                            if let detail = last.detail { Text(detail).font(.footnote).foregroundStyle(.secondary) }
                        }
                    }
                }
            }
        } header: {
            Text("While You Sleep")
        } footer: {
            Text("The watch measures your heart rate variability whenever you lie still, and your wrist temperature, between bedtime and wake-up. HRV goes to Health; the temperature stays in Elo. It uses about a tenth of the battery a night.")
        }
        .disabled(!link.canTalk)
    }

    private func binding(_ night: NightSettings, _ key: WritableKeyPath<NightSettings, Bool>) -> Binding<Bool> {
        Binding(get: { night[keyPath: key] }, set: { value in
            var changed = night
            changed[keyPath: key] = value
            companion.setNight(changed)
        })
    }

    private func time(_ night: NightSettings, _ key: WritableKeyPath<NightSettings, Int>) -> Binding<Date> {
        Binding(
            get: { Calendar.current.startOfDay(for: .now).addingTimeInterval(Double(night[keyPath: key]) * 60) },
            set: { date in
                let parts = Calendar.current.dateComponents([.hour, .minute], from: date)
                var changed = night
                changed[keyPath: key] = (parts.hour ?? 0) * 60 + (parts.minute ?? 0)
                companion.setNight(changed)
            }
        )
    }
}

/// Every reading of one kind, with a chart.
struct ReadingHistoryView: View {
    let kind: WatchReading.Kind
    @ObservedObject var readings: WatchReadings
    @State private var pdf: URL?

    var body: some View {
        let all = readings.all(kind)
        let charted = all.filter { $0.number != nil }.prefix(60)
        List {
            if charted.count >= 2 {
                Section {
                    Chart(Array(charted)) { reading in
                        LineMark(x: .value("Date", reading.date), y: .value(reading.unit, reading.number ?? 0))
                            .foregroundStyle(kind.color)
                            .interpolationMethod(.monotone)
                        PointMark(x: .value("Date", reading.date), y: .value(reading.unit, reading.number ?? 0))
                            .foregroundStyle(kind.color)
                            .symbolSize(24)
                    }
                    .chartYScale(domain: .automatic(includesZero: false))
                    .frame(height: 180)
                    .padding(.vertical, 6)
                } footer: {
                    Text(charted.first?.unit == "ms" ? "Heart rate variability (SDNN): higher is usually more rested." : "")
                }
            }
            if kind == .night, let last = all.first, let temps = last.temps, temps.count >= 2 {
                Section("Wrist Temperature, Last Night") {
                    Chart(temps.filter { $0.count >= 2 }, id: \.[0]) { row in
                        LineMark(x: .value("Time", Date(timeIntervalSince1970: row[0])), y: .value("°C", row[1]))
                            .foregroundStyle(Elo.attention)
                            .interpolationMethod(.monotone)
                    }
                    .chartYScale(domain: .automatic(includesZero: false))
                    .frame(height: 140)
                    .padding(.vertical, 6)
                }
            }
            Section {
                if all.isEmpty { Text("Nothing yet").foregroundStyle(.secondary) }
                ForEach(all) { reading in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(reading.headline).font(.body.weight(.semibold))
                            Text([reading.detail, reading.date.formatted(date: .abbreviated, time: .shortened)]
                                .compactMap { $0 }.joined(separator: " · "))
                                .font(.footnote).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if let file = reading.pdf {
                            Button("PDF") { pdf = EcgPDF.folder.appending(path: file) }
                                .buttonStyle(.bordered)
                        }
                    }
                }
                .onDelete { offsets in offsets.map { all[$0] }.forEach(readings.remove) }
            } footer: {
                Text("Kept on this iPhone. Deleting here doesn't remove what's in Health.")
            }
        }
        .navigationTitle(kind.title)
        .quickLookPreview($pdf)
    }
}

extension WatchReading.Kind {
    var color: Color {
        switch self {
        case .heart: Elo.attention
        case .oxygen: Elo.tint
        case .skin: Elo.tint
        case .hrv: Elo.tint
        case .body: Elo.tint
        case .ecg: Elo.attention
        case .breathe: Elo.confirm
        case .night: Elo.tint
        case .sweat: Elo.tint
        case .pressure: Elo.attention
        }
    }
}
