import Charts
import SwiftUI

// MARK: - Pieces used on several screens

/// Elo's mark: the two links, on the dark violet of the icon.
struct EloMark: View {
    var size: CGFloat = 56

    var body: some View {
        Image(systemName: "link")
            .font(.system(size: size * 0.46, weight: .bold))
            .foregroundStyle(
                LinearGradient(
                    colors: [Color(hex: 0xBAAAFF), Color(hex: 0x6CEACA)],
                    startPoint: .topLeading, endPoint: .bottomTrailing
                )
            )
            .frame(width: size, height: size)
            .background(Elo.brand, in: RoundedRectangle(cornerRadius: size * 0.26, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// A capsule to filter with: violet when chosen.
struct EloChip: View {
    let title: String
    let isOn: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(LocalizedStringKey(title))
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .foregroundStyle(isOn ? Color.white : Color.primary)
                .background(isOn ? Elo.action : Color(.secondarySystemGroupedBackground), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isOn ? .isSelected : [])
    }
}

/// The violet card that opens a screen about the app itself.
private struct EloBanner: View {
    let title: String
    let text: String

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            EloMark(size: 64)
                .shadow(color: .black.opacity(0.25), radius: 8, y: 4)
            Text(verbatim: "Elo")
                .font(.system(size: 34, weight: .bold))
            Text(LocalizedStringKey(title))
                .font(.headline)
            Text(LocalizedStringKey(text))
                .font(.subheadline)
                .opacity(0.85)
        }
        .foregroundStyle(.white)
        .padding(22)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            LinearGradient(colors: [Color(hex: 0x5B40C3), Color(hex: 0x3A2780)], startPoint: .topLeading, endPoint: .bottomTrailing),
            in: RoundedRectangle(cornerRadius: 28, style: .continuous)
        )
    }
}

// MARK: - Welcome

/// The first time Elo opens without a watch: what it is, what it may use, and pairing.
struct WelcomeView: View {
    @EnvironmentObject private var link: WatchLink
    @State private var step: Int
    let done: () -> Void

    init(start: Int = 0, done: @escaping () -> Void) {
        _step = State(initialValue: start)
        self.done = done
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    switch step {
                    case 0: intro
                    case 1: permissions
                    default: connect
                    }
                }
                .padding(.horizontal)
                .padding(.bottom, 24)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle(title)
            .toolbar {
                if step > 0 {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("Skip", action: done)
                    }
                }
            }
            .animation(.smooth, value: step)
        }
    }

    private var title: Text {
        switch step {
        case 0: Text(verbatim: "")
        case 1: Text("Permissions")
        default: Text("Connect")
        }
    }

    @ViewBuilder private var intro: some View {
        EloBanner(
            title: "Your watch and your iPhone, together.",
            text: "See messages on your wrist and follow your health and workouts on the iPhone."
        )
        .padding(.top, 12)
        Text("An independent project. Some features depend on permissions and on the watch.")
            .font(.subheadline)
            .foregroundStyle(.secondary)
            .card()
        Button("Get Started") { step = 1 }
            .buttonStyle(.eloProminent)
    }

    @ViewBuilder private var permissions: some View {
        Text("Choose what to share. Bluetooth is needed to connect.")
            .font(.subheadline)
            .foregroundStyle(.secondary)
        BluetoothPermission()
        HealthPermission(health: link.health)
        AlertsPermission()
        Text("Location is asked for later, only if you turn on weather or routes.")
            .font(.footnote)
            .foregroundStyle(.secondary)
        Button("Continue") { step = 2 }
            .buttonStyle(.eloProminent)
    }

    @ViewBuilder private var connect: some View {
        HStack(spacing: 14) {
            Group {
                if link.link == .connected {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 30))
                        .foregroundStyle(Elo.confirm)
                } else {
                    ProgressView().controlSize(.large)
                }
            }
            .frame(width: 40, height: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(link.watch?.name ?? "Galaxy Watch").font(.headline)
                Text(link.link.text).font(.subheadline).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
        }
        .card()
        .animation(.smooth, value: link.link)
        VStack(alignment: .leading, spacing: 14) {
            PairStep(number: 1, text: "On the watch, open Elo and tap Pair iPhone.")
            PairStep(number: 2, text: "On this iPhone, open Settings → Bluetooth and tap Galaxios.")
            PairStep(number: 3, text: "Come back here. Elo finds the watch by itself.")
        }
        .card()
        Button(action: done) {
            if link.link == .connected { Text("Done") } else { Text("Later") }
        }
        .buttonStyle(.eloProminent)
    }
}

private struct PairStep: View {
    let number: Int
    let text: String

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(verbatim: "\(number)")
                .font(.subheadline.weight(.bold))
                .foregroundStyle(.white)
                .frame(width: 26, height: 26)
                .background(Elo.action, in: Circle())
            Text(LocalizedStringKey(text))
                .font(.subheadline)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// One thing Elo may use, with its state or a button to allow it.
private struct PermissionRow: View {
    let title: String
    let detail: String
    let isAllowed: Bool
    var allow: (() -> Void)?

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(LocalizedStringKey(title)).font(.headline)
                Text(LocalizedStringKey(detail)).font(.subheadline).foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            if isAllowed {
                Label("Allowed", systemImage: "checkmark")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Elo.confirm)
            } else if let allow {
                Button("Allow", action: allow)
                    .buttonStyle(.borderedProminent)
                    .buttonBorderShape(.capsule)
                    .tint(Elo.action)
            }
        }
        .card()
    }
}

private struct BluetoothPermission: View {
    @EnvironmentObject private var link: WatchLink

    var body: some View {
        PermissionRow(
            title: "Bluetooth", detail: "To reach the watch",
            isAllowed: link.link != .notAllowed,
            allow: link.link == .notAllowed ? { openSettings() } : nil
        )
    }
}

private struct HealthPermission: View {
    @EnvironmentObject private var link: WatchLink
    @ObservedObject var health: HealthExporter

    var body: some View {
        if health.state != .unavailable {
            PermissionRow(
                title: "Apple Health", detail: "To save steps, heart rate and sleep",
                isAllowed: health.state == .on
            ) {
                Task { await link.turnOnHealth() }
            }
        }
    }
}

private struct AlertsPermission: View {
    @State private var isAllowed = false

    var body: some View {
        PermissionRow(title: "Notifications", detail: "For Find iPhone, the camera and alerts", isAllowed: isAllowed) {
            Task { isAllowed = await Alerts.ask() }
        }
        .task { isAllowed = await Alerts.areAllowed() }
    }
}

@MainActor private func openSettings() {
    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
}

// MARK: - Trends

/// A week or a month of the day's numbers, one card each.
struct TrendsView: View {
    @State private var days = 7

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 8) {
                    EloChip(title: "Week", isOn: days == 7) { days = 7 }
                    EloChip(title: "Month", isOn: days == 30) { days = 30 }
                }
                TrendCard(metric: .steps, days: days)
                TrendCard(metric: .heartRate, days: days)
                TrendCard(metric: .sleep, days: days)
                TrendCard(metric: .energy, days: days)
                TrendCard(metric: .distance, days: days)
            }
            .padding(.horizontal)
            .padding(.bottom, 24)
            .animation(.smooth, value: days)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("Trends")
    }
}

private struct TrendCard: View {
    @EnvironmentObject private var link: WatchLink
    let metric: Metric
    let days: Int

    var body: some View {
        let values = link.archive.daily(metric, days: days)
        NavigationLink(value: metric) {
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Label(metric.title, systemImage: metric.symbol)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(metric.color)
                    Spacer()
                    Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
                }
                Text(caption).font(.caption).foregroundStyle(.secondary)
                HStack(alignment: .firstTextBaseline, spacing: 3) {
                    Text(average(values).map(metric.text) ?? "--")
                        .font(.system(.title, design: .rounded, weight: .semibold))
                        .contentTransition(.numericText())
                    Text(metric.unit).font(.subheadline.weight(.medium)).foregroundStyle(.secondary)
                }
                if values.count > 1 {
                    chart(values)
                } else {
                    Text("Not enough data yet").font(.footnote).foregroundStyle(.secondary).padding(.vertical, 8)
                }
            }
            .card()
        }
        .buttonStyle(.plain)
    }

    private func chart(_ values: [ChartValue]) -> some View {
        let format: Date.FormatStyle = days > 7 ? .dateTime.day().month(.abbreviated) : .dateTime.weekday(.narrow)
        return Chart(values) { value in
            AreaMark(x: .value("Day", value.date, unit: .day), y: .value("Value", point(value)))
                .interpolationMethod(.catmullRom)
                .foregroundStyle(
                    LinearGradient(colors: [metric.color.opacity(0.35), metric.color.opacity(0)], startPoint: .top, endPoint: .bottom)
                )
            LineMark(x: .value("Day", value.date, unit: .day), y: .value("Value", point(value)))
                .interpolationMethod(.catmullRom)
                .foregroundStyle(metric.color)
                .lineStyle(StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
        }
        .chartYAxis(.hidden)
        .chartXAxis {
            AxisMarks(values: .stride(by: .day, count: days > 7 ? 7 : 1)) { _ in
                AxisValueLabel(format: format)
            }
        }
        .frame(height: 110)
        .padding(.top, 6)
    }

    /// Heart rate draws each day's lowest, which follows the resting rate.
    private func point(_ value: ChartValue) -> Double {
        metric == .heartRate ? value.low : value.high
    }

    private func average(_ values: [ChartValue]) -> Double? {
        if metric == .heartRate { return link.archive.restingHeartRate(days: days) }
        guard !values.isEmpty else { return nil }
        return values.reduce(0) { $0 + $1.high } / Double(values.count)
    }

    private var caption: String {
        switch metric {
        case .heartRate: String(localized: "Resting rate, estimate")
        case .sleep: String(localized: "Average per night")
        default: String(localized: "Daily average")
        }
    }
}

// MARK: - Find my watch

struct FindWatchView: View {
    @EnvironmentObject private var companion: Companion
    @EnvironmentObject private var link: WatchLink

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 12) {
                    Image(systemName: "applewatch")
                        .font(.system(size: 34))
                        .foregroundStyle(Elo.tint)
                        .symbolEffect(.pulse, isActive: companion.isWatchRinging)
                    Text(link.watch?.name ?? "Galaxy Watch").font(.title3.bold())
                    Label(link.link.text, systemImage: link.link == .connected ? "checkmark" : "antenna.radiowaves.left.and.right")
                        .font(.subheadline)
                        .foregroundStyle(link.link == .connected ? Elo.confirm : .secondary)
                    Button {
                        companion.findWatch(!companion.isWatchRinging)
                    } label: {
                        if companion.isWatchRinging {
                            Label("Stop Sound", systemImage: "speaker.slash.fill")
                        } else {
                            Label("Play Sound", systemImage: "speaker.wave.2.fill")
                        }
                    }
                    .buttonStyle(.eloProminent)
                    .disabled(!link.canTalk)
                    .padding(.top, 4)
                }
                .padding(.vertical, 8)
            } footer: {
                Text("The watch plays a loud sound, even when it's silent.")
            }

            Section {
                NavigationLink { WatchPlaceView(place: link.place) } label: {
                    LabeledContent {
                        if link.place.isLeftBehind { Text("Left Behind").foregroundStyle(Elo.attention) }
                    } label: {
                        IconLabel("Where You Left It", symbol: "mappin.and.ellipse", color: Elo.tint)
                    }
                }
            } footer: {
                Text("Your iPhone notes where the watch was when they part, and can warn you.")
            }
        }
        .navigationTitle("Find My Watch")
    }
}

// MARK: - Alerts

struct AlertsView: View {
    @EnvironmentObject private var companion: Companion
    @State private var isAllowed = true

    var body: some View {
        List {
            Section {
                Toggle(isOn: $companion.batteryAlerts) {
                    IconLabel("Watch Battery", symbol: "battery.25percent", color: Elo.tint)
                }
                Toggle(isOn: $companion.goalAlerts) {
                    IconLabel("Step Goal", symbol: "figure.walk", color: Elo.tint)
                }
                Toggle(isOn: $companion.nightAlerts) {
                    IconLabel("Night Summary", symbol: "moon.zzz.fill", color: Elo.tint)
                }
            } footer: {
                Text("When the watch's battery is low or full, when you reach your goal, and in the morning, how your night went.")
            }
            if !isAllowed {
                Section {
                    Button("Allow Notifications") {
                        Task {
                            if await !Alerts.ask(), let url = URL(string: UIApplication.openNotificationSettingsURLString) {
                                await UIApplication.shared.open(url)
                            }
                            isAllowed = await Alerts.areAllowed()
                        }
                    }
                } footer: {
                    Text("Notifications are off for Elo. Find iPhone and the camera need them too.")
                }
            }
            Section {
                NavigationLink { WatchDisplayView() } label: {
                    IconLabel("Sound and Vibration on the Watch", symbol: "speaker.wave.2", color: Elo.tint)
                }
            } footer: {
                Text("Your iPhone's notifications reach the watch while it's connected. Choose which apps in the iPhone's Settings → Notifications.")
            }
        }
        .navigationTitle("Alerts")
        .task { isAllowed = await Alerts.areAllowed() }
    }
}

// MARK: - Zones and goals

struct GoalsView: View {
    @EnvironmentObject private var companion: Companion

    var body: some View {
        List {
            Section {
                Stepper(value: $companion.stepGoal, in: 1000...50_000, step: 500) {
                    LabeledContent {
                        Text(companion.stepGoal.formatted()).monospacedDigit()
                    } label: {
                        IconLabel("Daily Steps", symbol: "figure.walk", color: Elo.tint)
                    }
                }
            } header: {
                Text("Goal")
            } footer: {
                Text("The ring on Today closes when you reach it.")
            }

            Section {
                Stepper(value: $companion.maxHeartRate, in: 140...220) {
                    LabeledContent {
                        Text(verbatim: "\(companion.maxHeartRate) bpm").monospacedDigit()
                    } label: {
                        IconLabel("Maximum Heart Rate", symbol: "heart", color: Elo.tint)
                    }
                }
                ForEach([4, 3, 2, 1, 0], id: \.self) { zone in
                    HStack(spacing: 12) {
                        Text(verbatim: "Z\(zone + 1)")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(HeartZone.colors[zone])
                            .frame(width: 30, alignment: .leading)
                        Text(HeartZone.names[zone])
                        Spacer()
                        Text(HeartZone.range(zone, max: companion.maxHeartRate))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                    }
                }
            } header: {
                Text("Heart Rate Zones")
            } footer: {
                Text("A common estimate is 220 minus your age. Workouts show the time in each zone.")
            }
        }
        .navigationTitle("Zones & Goals")
    }
}

// MARK: - Apple Health

struct HealthView: View {
    @EnvironmentObject private var link: WatchLink

    private let saved: [(String, String)] = [
        ("Steps", "figure.walk"), ("Distance", "point.topleft.down.to.point.bottomright.curvepath"),
        ("Flights Climbed", "figure.stairs"), ("Heart Rate", "heart"), ("Sleep", "bed.double"),
        ("Workouts", "figure.run"), ("Blood Oxygen", "drop"), ("Heart Rate Variability", "waveform.path.ecg"),
        ("Body Fat", "figure.arms.open")
    ]

    var body: some View {
        List {
            Section {
                HealthToggle(health: link.health)
            }
            Section {
                ForEach(saved, id: \.0) { item in
                    IconLabel(item.0, symbol: item.1, color: Elo.tint)
                }
            } header: {
                Text("What Elo Saves")
            } footer: {
                Text("Measurements are saved when you take them. In the Health app you choose which other apps may read them.")
            }
            Section {
                Button {
                    link.refresh()
                } label: {
                    Label("Sync Now", systemImage: "arrow.triangle.2.circlepath")
                }
                .disabled(link.link != .connected)
                if let url = URL(string: "x-apple-health://") {
                    Link(destination: url) { Label("Open Health", systemImage: "heart.text.square") }
                }
            }
        }
        .navigationTitle("Apple Health")
    }
}

/// Turns on saving to Apple Health, or says why it can't.
struct HealthToggle: View {
    @EnvironmentObject private var link: WatchLink
    @ObservedObject var health: HealthExporter

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if health.state == .unavailable {
                IconLabel("Apple Health", symbol: "heart", color: Elo.tint)
            } else {
                Toggle(isOn: isOn) { IconLabel("Save to Apple Health", symbol: "heart", color: Elo.tint) }
            }
            Text(message)
                .font(.footnote)
                .foregroundStyle(health.state == .on ? Elo.confirm : .secondary)
        }
    }

    private var isOn: Binding<Bool> {
        Binding(
            get: { health.state != .off },
            set: { on in
                if on { Task { await link.turnOnHealth() } } else { health.turnOff() }
            }
        )
    }

    private var message: String {
        switch health.state {
        case .off: String(localized: "Save your watch's data to Health")
        case .on: String(localized: "Saving steps, heart rate and sleep")
        case .unavailable: String(localized: "This install of Elo can't use Health. Your data stays in this app.")
        case .failed(let reason): reason
        }
    }
}

/// What the Watch tab shows next to Apple Health.
struct HealthState: View {
    @ObservedObject var health: HealthExporter

    var body: some View {
        switch health.state {
        case .on: Text("On")
        case .off: Text("Off")
        case .unavailable, .failed: Image(systemName: "exclamationmark.triangle").foregroundStyle(Elo.attention)
        }
    }
}

// MARK: - Share

struct ShareView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                ShareCard()
                VStack(alignment: .leading, spacing: 12) {
                    Text("From Other Apps").font(.headline)
                    Text("In Photos, Files or Safari, tap Share and choose Elo to send it to the watch. Shortcuts can send too, with Send to Watch.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                .card()
                VStack(alignment: .leading, spacing: 12) {
                    Text("From the Watch").font(.headline)
                    Text("Screenshots and voice memos go to this iPhone from Share on the watch: photos to Photos, the rest to Files.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                .card()
            }
            .padding(.horizontal)
            .padding(.bottom, 24)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("Share")
    }
}

// MARK: - Data

struct DataView: View {
    @EnvironmentObject private var companion: Companion
    @State private var size: Int64?

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 4) {
                    Text("On This iPhone").font(.subheadline).foregroundStyle(.secondary)
                    Text(size.map { $0.formatted(.byteCount(style: .file)) } ?? "…")
                        .font(.system(.largeTitle, design: .rounded, weight: .bold))
                        .contentTransition(.numericText())
                }
                .padding(.vertical, 6)
                LabeledContent("Workouts", value: companion.library.workouts.count.formatted())
            } footer: {
                Text("Elo keeps everything on this iPhone. Nothing goes to a server.")
            }
            Section {
                ExportRow()
            } footer: {
                Text("Workouts as GPX files, and the last 30 days of health data as a table.")
            }
        }
        .navigationTitle("Data")
        .task { size = await Task.detached(priority: .utility) { Self.storedBytes() }.value }
    }

    /// Everything the app keeps: its documents and its library.
    nonisolated private static func storedBytes() -> Int64 {
        let files = FileManager.default
        var total: Int64 = 0
        for root in [URL.documentsDirectory, URL.libraryDirectory] {
            guard let items = files.enumerator(at: root, includingPropertiesForKeys: [.fileSizeKey]) else { continue }
            for case let url as URL in items {
                total += Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
            }
        }
        return total
    }
}

// MARK: - About

struct AboutView: View {
    @EnvironmentObject private var link: WatchLink

    private var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
    }

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 10) {
                    EloMark(size: 60)
                    Text(verbatim: "Elo \(version)").font(.title2.bold())
                    if let model = link.details?.model {
                        Text(verbatim: "\(link.watch?.name ?? "Galaxy Watch") • \(model)").font(.subheadline)
                    }
                    Text("Independent project").font(.footnote).foregroundStyle(.secondary)
                }
                .padding(.vertical, 8)
            }
            Section {
                NavigationLink { WatchDetailsView() } label: {
                    IconLabel(String(localized: "About \(link.watch?.name ?? String(localized: "Your Watch"))"), symbol: "applewatch", color: Elo.tint)
                }
                if let url = URL(string: "https://github.com/pedro-canedo/galaxios") {
                    Link(destination: url) {
                        IconLabel("Source Code", symbol: "chevron.left.forwardslash.chevron.right", color: Elo.tint)
                    }
                }
            } footer: {
                Text("Elo is built on Galaxios, open source under the MIT license. It isn't made by Apple or Samsung.")
            }
        }
        .navigationTitle("About Elo")
    }
}
