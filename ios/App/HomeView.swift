import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

struct HomeView: View {
    @EnvironmentObject private var link: WatchLink
    @EnvironmentObject private var companion: Companion

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    WatchHero()
                    if link.link == .bluetoothOff || link.link == .notAllowed || link.watch == nil {
                        ConnectCard()
                    }
                    QuickActions()
                    NightCard(readings: companion.readings)
                    DayGlance(weather: companion.weather, agenda: companion.agenda)
                    Text("On Your Watch").font(.title3.bold()).padding(.top, 6)
                    OnWatchCard(readings: companion.readings, library: companion.library)
                    LatestReadingsStrip(readings: companion.readings)
                    HStack(alignment: .firstTextBaseline) {
                        Text("Your Health").font(.title3.bold())
                        Spacer()
                        NavigationLink { TrendsView() } label: {
                            HStack(spacing: 3) {
                                Text("Trends")
                                Image(systemName: "chevron.right").font(.footnote.weight(.semibold))
                            }
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(Elo.tint)
                        }
                    }
                    .padding(.top, 8)
                    ActivityCard()
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible())], spacing: 12) {
                        NavigationLink(value: Metric.heartRate) { MetricCard(metric: .heartRate) }
                        NavigationLink(value: Metric.heartRate) { RestingCard() }
                        NavigationLink(value: Metric.sleep) { MetricCard(metric: .sleep) }
                        NavigationLink(value: Metric.energy) { MetricCard(metric: .energy) }
                    }
                    .buttonStyle(.plain)
                    // Only while it's off: once on, it lives under Watch → Apple Health
                    HealthCard(health: link.health)
                }
                .padding(.horizontal)
                .padding(.bottom, 24)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Today")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Text(Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide)).uppercased())
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationDestination(for: Metric.self) { MetricView(metric: $0) }
            .refreshable { link.refresh() }
        }
    }
}

extension View {
    /// The rounded card used throughout.
    func card() -> some View {
        padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                Color(.secondarySystemGroupedBackground),
                in: RoundedRectangle(cornerRadius: 20, style: .continuous)
            )
    }
}

/// The watch at a glance: battery ring, name and what it's doing. Opens its details.
private struct WatchCard: View {
    @EnvironmentObject private var link: WatchLink

    var body: some View {
        NavigationLink { WatchDetailsView() } label: {
            HStack(spacing: 18) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(link.watch?.name ?? "Galaxy Watch")
                        .font(.headline)
                    if link.link == .connected {
                        Label("Connected", systemImage: "checkmark")
                            .font(.subheadline)
                            .foregroundStyle(Color(hex: 0x6CEACA))
                    }
                    Text(link.watch?.battery.map { "\($0)%" } ?? "--")
                        .font(.system(size: 40, weight: .bold))
                        .monospacedDigit()
                        .contentTransition(.numericText())
                        .padding(.top, 6)
                    Text(caption)
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.8))
                }
                Spacer(minLength: 0)
                BatteryRing(battery: link.watch?.battery, isCharging: link.watch?.isCharging ?? false)
                    .frame(width: 96, height: 96)
                    .foregroundStyle(.white)
            }
            .foregroundStyle(.white)
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                LinearGradient(colors: [Color(hex: 0x5B40C3), Color(hex: 0x3A2780)], startPoint: .topLeading, endPoint: .bottomTrailing),
                in: RoundedRectangle(cornerRadius: 24, style: .continuous)
            )
            .environment(\.colorScheme, .dark)
        }
        .buttonStyle(.plain)
    }

    private var caption: String {
        guard let watch = link.watch else { return link.link.text }
        guard link.link == .connected else {
            return String(localized: "Last seen \(watch.updatedAt.formatted(.relative(presentation: .named)))")
        }
        if link.isSyncing { return String(localized: "Updating…") }
        if watch.isCharging { return String(localized: "Charging") }
        let synced = String(localized: "Synced • \(watch.updatedAt.formatted(date: .omitted, time: .shortened))")
        switch watch.isOnWrist {
        case true?: return synced
        case false?: return String(localized: "Not being worn")
        case nil: return synced
        }
    }
}

extension WatchLink.Link {
    var text: String {
        switch self {
        case .bluetoothOff: String(localized: "Bluetooth is off")
        case .notAllowed: String(localized: "Bluetooth isn't allowed")
        case .searching: String(localized: "Looking for your watch…")
        case .connecting: String(localized: "Connecting…")
        case .connected: String(localized: "Connected")
        }
    }
}

/// What to do when there's no watch to show.
private struct ConnectCard: View {
    @EnvironmentObject private var link: WatchLink

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title).font(.headline)
            Text(message).font(.subheadline).foregroundStyle(.secondary)
            if link.link == .notAllowed, let settings = URL(string: UIApplication.openSettingsURLString) {
                Link("Open Settings", destination: settings)
                    .font(.headline)
                    .padding(.top, 4)
            }
        }
        .card()
    }

    private var title: String {
        switch link.link {
        case .bluetoothOff: String(localized: "Turn On Bluetooth")
        case .notAllowed: String(localized: "Allow Bluetooth")
        default: String(localized: "Connect Your Watch")
        }
    }

    private var message: String {
        switch link.link {
        case .bluetoothOff: String(localized: "Elo uses Bluetooth to reach your watch.")
        case .notAllowed: String(localized: "Elo needs Bluetooth to read your watch's battery and health data.")
        default: String(localized: "Open Elo on your watch and pair it with this iPhone. It then shows up here by itself.")
        }
    }
}

/// Today's movement: the ring closes when the step goal is reached.
private struct ActivityCard: View {
    @EnvironmentObject private var link: WatchLink
    @EnvironmentObject private var companion: Companion

    var body: some View {
        let steps = link.archive.today(.steps) ?? 0
        let progress = steps / Double(max(companion.stepGoal, 1))
        HStack(spacing: 20) {
            ProgressRing(progress: progress, lineWidth: 13) {
                Image(systemName: "figure.walk").font(.title2.weight(.semibold)).foregroundStyle(Color.move)
            }
            .frame(width: 112, height: 112)
            .animation(.smooth, value: progress)
            VStack(alignment: .leading, spacing: 10) {
                row(.steps, detail: String(localized: "of \(companion.stepGoal.formatted())"))
                row(.distance, detail: Metric.distance.unit)
                row(.floors, detail: nil)
            }
            Spacer(minLength: 0)
        }
        .card()
    }

    private func row(_ metric: Metric, detail: String?) -> some View {
        NavigationLink(value: metric) {
            HStack {
                VStack(alignment: .leading, spacing: 0) {
                    Text(metric.title).font(.caption).foregroundStyle(.secondary)
                    HStack(alignment: .firstTextBaseline, spacing: 2) {
                        Text(link.archive.today(metric).map(metric.text) ?? "--")
                            .font(.system(.title3, design: .rounded, weight: .semibold))
                            .foregroundStyle(metric == .steps ? Color.move : .primary)
                            .contentTransition(.numericText())
                        if let detail {
                            Text(detail).font(.system(.footnote, design: .rounded, weight: .medium))
                                .foregroundStyle(.secondary)
                        }
                    }
                    .lineLimit(1)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }
}

private struct MetricCard: View {
    @EnvironmentObject private var link: WatchLink
    let metric: Metric

    var body: some View {
        let value = link.archive.today(metric)
        ValueCard(
            title: metric.title, symbol: metric.symbol, color: metric.color,
            value: value.map(metric.text), unit: metric.unit, caption: caption
        )
    }

    private var caption: String {
        guard let latest = link.archive.latest(metric) else { return String(localized: "No data yet") }
        return switch metric {
        case .heartRate: latest.startDate.formatted(.relative(presentation: .named))
        case .sleep: String(localized: "Last night")
        default: String(localized: "Today")
        }
    }
}

private struct RestingCard: View {
    @EnvironmentObject private var link: WatchLink

    var body: some View {
        let rate = link.archive.restingHeartRate(days: 7)
        ValueCard(
            title: String(localized: "Resting Rate"), symbol: "heart", color: Elo.attention, value: rate.map(Metric.heartRate.text),
            unit: "bpm", caption: rate == nil ? String(localized: "Needs a day of data") : String(localized: "Estimate, 7 days")
        )
    }
}

private struct ValueCard: View {
    let title: String, symbol: String, color: Color
    let value: String?, unit: String, caption: String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Label(title, systemImage: symbol)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(color)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            Spacer(minLength: 10)
            HStack(alignment: .firstTextBaseline, spacing: 3) {
                Text(value ?? "--")
                    .font(.system(.title, design: .rounded, weight: .semibold))
                    .contentTransition(.numericText())
                Text(unit)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.secondary)
            }
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            Text(caption)
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(1)
        }
        .frame(minHeight: 92)
        .card()
        .accessibilityElement(children: .combine)
    }
}

/// Turns on saving to Apple Health, or says why it can't.
private struct HealthCard: View {
    @EnvironmentObject private var link: WatchLink
    @ObservedObject var health: HealthExporter

    var body: some View {
        if health.state == .off { content }
    }

    private var content: some View {
        HStack(spacing: 12) {
            Image(systemName: "heart")
                .font(.title3)
                .foregroundStyle(Elo.attention)
                .frame(width: 40, height: 40)
                .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text("Apple Health").font(.headline)
                Text(message).font(.subheadline).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            if health.state != .unavailable {
                Toggle("Apple Health", isOn: isOn).labelsHidden()
            }
        }
        .card()
        .padding(.top, 8)
    }

    private var isOn: Binding<Bool> {
        Binding(
            get: { health.state != .off },
            set: { on in
                if on {
                    Task { await link.turnOnHealth() }
                } else {
                    health.turnOff()
                }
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

/// A symbol over one short word, the same size in each of the three buttons.
private struct ShareButtonLabel: View {
    let title: String
    let symbol: String

    var body: some View {
        VStack(spacing: 6) {
            Image(systemName: symbol).font(.title3)
            Text(LocalizedStringKey(title))
                .font(.footnote.weight(.semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, minHeight: 52)
    }
}

/// Sends the clipboard or a photo to the watch.
struct ShareCard: View {
    @EnvironmentObject private var link: WatchLink
    @State private var photo: PhotosPickerItem?
    @State private var picksFile = false
    @State private var status: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Share with Watch").font(.headline)
            HStack(spacing: 10) {
                Button {
                    guard let text = UIPasteboard.general.string, !text.isEmpty else {
                        status = String(localized: "The clipboard is empty.")
                        return
                    }
                    report { try Sharing.send(text: text) } done: { String(localized: "Copied to the watch's clipboard.") }
                } label: {
                    ShareButtonLabel(title: "Clipboard", symbol: "doc.on.clipboard")
                }
                PhotosPicker(selection: $photo, matching: .images) {
                    ShareButtonLabel(title: "Photo", symbol: "photo")
                }
                Button {
                    picksFile = true
                } label: {
                    ShareButtonLabel(title: "File", symbol: "doc")
                }
            }
            .buttonStyle(.bordered)
            .disabled(link.link != .connected)
            Text(status ?? String(localized: "Text you copy on the watch comes to this iPhone's clipboard. Send a Wear OS app or watch face as a file, and the watch offers to install it."))
                .font(.footnote)
                .foregroundStyle(.secondary)
        }
        .card()
        .fileImporter(isPresented: $picksFile, allowedContentTypes: [.item]) { result in
            guard case .success(let url) = result else { return }
            let opened = url.startAccessingSecurityScopedResource()
            defer { if opened { url.stopAccessingSecurityScopedResource() } }
            guard let data = try? Data(contentsOf: url) else {
                status = String(localized: "Couldn't open that file.")
                return
            }
            let isApp = url.pathExtension.lowercased() == "apk"
            status = String(localized: "Sending…")
            report { try Sharing.send(file: data, name: url.lastPathComponent, type: UTType(filenameExtension: url.pathExtension)) } done: {
                isApp ? String(localized: "On its way. The watch asks before it installs it.") : String(localized: "On its way. It's in the watch's Downloads, Music or Gallery.")
            }
        }
        .onChange(of: photo) { _, item in
            guard let item else { return }
            photo = nil
            status = String(localized: "Sending…")
            Task {
                guard let data = try? await item.loadTransferable(type: Data.self) else {
                    status = String(localized: "Couldn't open that photo.")
                    return
                }
                report { try Sharing.send(file: data, name: "Photo.jpg", type: .image) } done: {
                    String(localized: "On its way. It shows up in the watch's Gallery.")
                }
            }
        }
    }

    private func report(_ send: () throws -> Void, done: () -> String) {
        do {
            try send()
            status = done()
        } catch let failure as Sharing.Failure {
            status = String(localized: failure.localizedStringResource)
        } catch {
            status = error.localizedDescription
        }
    }
}
