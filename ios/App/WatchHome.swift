import SwiftUI
import UIKit

/// The top of Home: the watch itself, drawn, with its time, battery and steps, and the iPhone's
/// battery beside it. Opens the watch's details.
struct WatchHero: View {
    @EnvironmentObject private var link: WatchLink
    @EnvironmentObject private var companion: Companion

    var body: some View {
        NavigationLink { WatchDetailsView() } label: {
            VStack(spacing: 16) {
                WatchFace(
                    battery: link.watch?.battery,
                    isCharging: link.watch?.isCharging ?? false,
                    steps: link.archive.today(.steps),
                    goal: companion.stepGoal,
                    isConnected: link.link == .connected
                )
                .frame(width: 212, height: 212)
                VStack(spacing: 8) {
                    Text(link.watch?.name ?? "Galaxy Watch").font(.headline)
                    HStack(spacing: 6) {
                        Circle().fill(link.link == .connected ? Color(hex: 0x6CEACA) : .secondary).frame(width: 7, height: 7)
                        Text(caption).font(.subheadline).foregroundStyle(.secondary)
                    }
                    Batteries()
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 22)
            .background(
                LinearGradient(colors: [Color(hex: 0x2A1F55), Color(hex: 0x15102B)], startPoint: .top, endPoint: .bottom),
                in: RoundedRectangle(cornerRadius: 28, style: .continuous)
            )
            .foregroundStyle(.white)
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
        if watch.isOnWrist == false { return String(localized: "Not being worn") }
        return String(localized: "Synced • \(watch.updatedAt.formatted(date: .omitted, time: .shortened))")
    }
}

/// The watch's battery and the iPhone's, side by side, each with its own glyph.
private struct Batteries: View {
    @EnvironmentObject private var link: WatchLink

    var body: some View {
        TimelineView(.periodic(from: .now, by: 60)) { _ in
            HStack(spacing: 18) {
                level(symbol: "applewatch", battery: link.watch?.battery, isCharging: link.watch?.isCharging ?? false)
                if let phone = phoneBattery {
                    level(symbol: "iphone", battery: phone, isCharging: UIDevice.current.batteryState == .charging || UIDevice.current.batteryState == .full)
                }
            }
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 14)
        .padding(.vertical, 7)
        .background(.white.opacity(0.08), in: Capsule())
    }

    private var phoneBattery: Int? {
        let level = UIDevice.current.batteryLevel
        return level < 0 ? nil : Int((level * 100).rounded())
    }

    private func level(symbol: String, battery: Int?, isCharging: Bool) -> some View {
        HStack(spacing: 5) {
            Image(systemName: symbol).foregroundStyle(.secondary)
            Image(systemName: Self.battery(battery, isCharging: isCharging))
                .foregroundStyle(battery.map { $0 <= 20 && !isCharging } == true ? Color(hex: 0xFF918D) : .white)
            Text(battery.map { "\($0)%" } ?? "--").monospacedDigit()
        }
        .accessibilityElement(children: .combine)
    }

    static func battery(_ level: Int?, isCharging: Bool) -> String {
        if isCharging { return "battery.100percent.bolt" }
        guard let level else { return "battery.0percent" }
        switch level {
        case 88...: return "battery.100percent"
        case 63..<88: return "battery.75percent"
        case 38..<63: return "battery.50percent"
        case 13..<38: return "battery.25percent"
        default: return "battery.0percent"
        }
    }
}

/// A round Galaxy Watch face: the case and its two keys, a battery ring, a steps ring, the time.
struct WatchFace: View {
    let battery: Int?
    let isCharging: Bool
    let steps: Double?
    let goal: Int
    let isConnected: Bool

    var body: some View {
        GeometryReader { geometry in
            let side = min(geometry.size.width, geometry.size.height)
            ZStack {
                // The keys, on the right, where the fingers go for ECG and body composition
                ForEach([-28.0, 28.0], id: \.self) { angle in
                    Capsule()
                        .fill(LinearGradient(colors: [Color(white: 0.62), Color(white: 0.32)], startPoint: .top, endPoint: .bottom))
                        .frame(width: side * 0.07, height: side * 0.12)
                        .offset(x: side * 0.49)
                        .rotationEffect(.degrees(angle))
                }
                Circle()
                    .fill(LinearGradient(colors: [Color(white: 0.5), Color(white: 0.16)], startPoint: .topLeading, endPoint: .bottomTrailing))
                Circle().fill(.black).padding(side * 0.04)
                ring(battery.map { Double($0) / 100 } ?? 0, color: batteryColor, width: side * 0.035)
                    .padding(side * 0.085)
                ring(min((steps ?? 0) / Double(max(goal, 1)), 1), color: Color(hex: 0xBAAAFF), width: side * 0.035)
                    .padding(side * 0.135)
                TimelineView(.everyMinute) { context in
                    VStack(spacing: side * 0.012) {
                        Text(context.date.formatted(.dateTime.weekday(.abbreviated).day()).uppercased())
                            .font(.system(size: side * 0.065, weight: .semibold))
                            .foregroundStyle(Color(hex: 0xBAAAFF))
                        Text(context.date.formatted(date: .omitted, time: .shortened))
                            .font(.system(size: side * 0.2, weight: .semibold, design: .rounded))
                            .monospacedDigit()
                            .minimumScaleFactor(0.5)
                            .lineLimit(1)
                        HStack(spacing: side * 0.02) {
                            Image(systemName: "figure.walk")
                            Text(steps.map { Int($0).formatted() } ?? "--").monospacedDigit()
                        }
                        .font(.system(size: side * 0.062, weight: .medium))
                        .foregroundStyle(.white.opacity(0.75))
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, side * 0.2)
                }
                if !isConnected {
                    Circle().fill(.black.opacity(0.45)).padding(side * 0.04)
                }
            }
            .frame(width: side, height: side)
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityHidden(true)
    }

    private var batteryColor: Color {
        guard let battery else { return .gray }
        return battery <= 20 && !isCharging ? Color(hex: 0xFF918D) : Color(hex: 0x6CEACA)
    }

    private func ring(_ progress: Double, color: Color, width: CGFloat) -> some View {
        ZStack {
            Circle().stroke(color.opacity(0.18), lineWidth: width)
            Circle()
                .trim(from: 0, to: progress)
                .stroke(color, style: StrokeStyle(lineWidth: width, lineCap: .round))
                .rotationEffect(.degrees(-90))
        }
    }
}

/// What the watch does most from here, one tap each.
struct QuickActions: View {
    @EnvironmentObject private var link: WatchLink
    @EnvironmentObject private var companion: Companion
    @State private var showsAll = false

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            Button { companion.findWatch(!companion.isWatchRinging) } label: {
                bubble("Find", symbol: "applewatch.radiowaves.left.and.right", isOn: companion.isWatchRinging)
            }
            .disabled(!link.canTalk)
            Button { companion.setDoNotDisturb(!(companion.watchDoNotDisturb ?? false)) } label: {
                bubble("Silence", symbol: "moon.fill", isOn: companion.watchDoNotDisturb == true)
            }
            .disabled(!link.canTalk || !companion.canSetDoNotDisturb)
            Button { companion.showsCamera = true } label: {
                bubble("Camera", symbol: "camera.fill", isOn: false)
            }
            .disabled(!link.canTalk)
            Menu {
                ForEach([WatchReading.Kind.heart, .oxygen, .hrv, .ecg, .body, .skin]) { kind in
                    Button(kind.title, systemImage: kind.symbol) { companion.quickStart(kind) }
                }
                Divider()
                Button("All Measurements", systemImage: "list.bullet") { showsAll = true }
            } label: {
                bubble("Measure", symbol: "waveform.path.ecg", isOn: false)
            }
            .disabled(!link.canTalk)
        }
        .buttonStyle(.plain)
        .navigationDestination(isPresented: $showsAll) { MeasureView(readings: companion.readings) }
    }

    private func bubble(_ title: LocalizedStringKey, symbol: String, isOn: Bool) -> some View {
        VStack(spacing: 7) {
            Image(systemName: symbol)
                .font(.system(size: 21, weight: .medium))
                .symbolEffect(.pulse, isActive: isOn && symbol.hasPrefix("applewatch"))
                .frame(width: 58, height: 58)
                .foregroundStyle(isOn ? .white : Elo.tint)
                .background(isOn ? AnyShapeStyle(Elo.action) : AnyShapeStyle(Color(.secondarySystemGroupedBackground)), in: Circle())
            Text(title).font(.caption).foregroundStyle(.primary).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity)
        .contentShape(Rectangle())
    }
}

/// What's next and what's latest, from the watch: the alarm, a measurement, a workout, the
/// blood pressure calibration.
struct OnWatchCard: View {
    @EnvironmentObject private var companion: Companion
    @ObservedObject var readings: WatchReadings
    @ObservedObject var library: WorkoutLibrary
    @ObservedObject private var pressure = PressureLog.shared

    var body: some View {
        VStack(spacing: 0) {
            if let alarm = companion.nextWatchAlarm, alarm > .now {
                NavigationLink { WatchAlarmsView() } label: {
                    row(symbol: "alarm.fill", color: Color(hex: 0xF2B84B), title: String(localized: "Next Alarm"), value: Self.when(alarm), detail: nil)
                }
                Divider().padding(.leading, 52)
            }
            if let reading = readings.history.first(where: { $0.kind != .pressure }) {
                NavigationLink { ReadingHistoryView(kind: reading.kind, readings: readings) } label: {
                    row(symbol: reading.kind.symbol, color: reading.kind.color, title: reading.kind.title,
                        value: reading.headline, detail: reading.date.formatted(.relative(presentation: .named)))
                }
                Divider().padding(.leading, 52)
            }
            if let workout = library.workouts.first {
                NavigationLink { WorkoutView(workout: workout, library: library) } label: {
                    row(symbol: workout.sport.symbol, color: Elo.confirm, title: workout.sport.title,
                        value: Self.distance(workout), detail: workout.startDate.formatted(.relative(presentation: .named)))
                }
                Divider().padding(.leading, 52)
            }
            NavigationLink { PressureView(readings: readings) } label: {
                row(symbol: "heart.text.square.fill", color: Elo.attention, title: String(localized: "Blood Pressure"),
                    value: pressure.isEnough ? String(localized: "Calibrated") : "\(min(pressure.counted.count, PressureLog.needed))/\(PressureLog.needed)",
                    detail: pressureDetail)
            }
        }
        .buttonStyle(.plain)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private var pressureDetail: String {
        if pressure.isEnough { return String(localized: "Calibration complete") }
        guard let next = pressure.nextCounts, next > .now else { return String(localized: "Calibrate now with your cuff") }
        return String(localized: "Next counts from \(next.formatted(date: .omitted, time: .shortened))")
    }

    private func row(symbol: String, color: Color, title: String, value: String, detail: String?) -> some View {
        HStack(spacing: 12) {
            Image(systemName: symbol)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .background(color, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.subheadline).foregroundStyle(.secondary)
                Text(value).font(.body.weight(.semibold)).monospacedDigit()
            }
            Spacer(minLength: 8)
            if let detail { Text(detail).font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.trailing) }
            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
        .contentShape(Rectangle())
    }

    static func when(_ date: Date) -> String {
        let time = date.formatted(date: .omitted, time: .shortened)
        if Calendar.current.isDateInToday(date) { return String(localized: "Today, \(time)") }
        if Calendar.current.isDateInTomorrow(date) { return String(localized: "Tomorrow, \(time)") }
        return date.formatted(.dateTime.weekday(.abbreviated).hour().minute())
    }

    static func distance(_ workout: Workout) -> String {
        guard workout.distance >= 50 else {
            return Duration.seconds(workout.active).formatted(.units(allowed: [.hours, .minutes], width: .abbreviated))
        }
        return Measurement(value: workout.distance / 1000, unit: UnitLength.kilometers)
            .formatted(.measurement(width: .abbreviated, usage: .road, numberFormatStyle: .number.precision(.fractionLength(2))))
    }
}

/// The latest of each measurement, side by side, to scroll through.
struct LatestReadingsStrip: View {
    @ObservedObject var readings: WatchReadings

    private static let kinds: [WatchReading.Kind] = [.heart, .oxygen, .hrv, .ecg, .body, .skin, .night]

    var body: some View {
        let latest = readings.latest
        let shown = Self.kinds.compactMap { latest[$0] }
        if !shown.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(shown) { reading in
                        NavigationLink { ReadingHistoryView(kind: reading.kind, readings: readings) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                Image(systemName: reading.kind.symbol)
                                    .font(.system(size: 17, weight: .semibold))
                                    .foregroundStyle(reading.kind.color)
                                Text(reading.kind.title).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                                Text(reading.headline).font(.headline).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
                                Text(reading.date.formatted(.relative(presentation: .named)))
                                    .font(.caption2).foregroundStyle(.tertiary).lineLimit(1)
                            }
                            .frame(width: 128, alignment: .leading)
                            .padding(12)
                            .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .scrollClipDisabled()
        }
    }
}

/// The weather and what's next in the calendar, as the watch's own cards show them, from what the
/// iPhone last sent it.
struct DayGlance: View {
    @EnvironmentObject private var companion: Companion
    @Environment(\.openURL) private var openURL
    @ObservedObject var weather: WeatherService
    @ObservedObject var agenda: AgendaService

    var body: some View {
        VStack(spacing: 12) {
            if weather.isOn, let now = SentWeather(weather.message) {
                NavigationLink { ForecastView(weather: now) } label: { weatherCard(now) }
                    .buttonStyle(.plain)
            }
            if agenda.isOn, let next = SentAgenda(agenda.message), !next.upcoming.isEmpty || next.todos > 0 {
                Button { openURL(URL(string: "calshow:\(Date.now.timeIntervalSinceReferenceDate)")!) } label: { agendaCard(next) }
                    .buttonStyle(.plain)
            }
            if !weather.isOn || !agenda.isOn {
                HStack(spacing: 10) {
                    if !weather.isOn {
                        Button { companion.setWeather(true) } label: { offer("Weather", symbol: "cloud.sun.fill") }
                    }
                    if !agenda.isOn {
                        Button { Task { await companion.setAgenda(true) } } label: { offer("Calendar", symbol: "calendar") }
                    }
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func offer(_ title: LocalizedStringKey, symbol: String) -> some View {
        HStack(spacing: 8) {
            Image(systemName: symbol).foregroundStyle(Elo.tint)
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(.subheadline.weight(.semibold))
                Text("Show on watch").font(.caption).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            Image(systemName: "plus.circle.fill").foregroundStyle(Elo.tint)
        }
        .padding(12)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    private func weatherCard(_ now: SentWeather) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(now.place).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    Text("\(now.temperature)°").font(.system(size: 44, weight: .semibold, design: .rounded))
                    Text("High \(String(now.high))° • Low \(String(now.low))°").font(.footnote).foregroundStyle(.secondary)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 6) {
                    Image(systemName: SentWeather.symbol(now.code, isDay: now.isDay))
                        .symbolRenderingMode(.multicolor)
                        .font(.system(size: 34))
                    Text(SentWeather.condition(now.code)).font(.subheadline.weight(.medium))
                }
            }
            if !now.hours.isEmpty {
                HStack(spacing: 0) {
                    ForEach(now.hours, id: \.time) { hour in
                        VStack(spacing: 5) {
                            Text(Date(timeIntervalSince1970: TimeInterval(hour.time)).formatted(.dateTime.hour()))
                                .font(.caption2).foregroundStyle(.secondary)
                            Image(systemName: SentWeather.symbol(hour.code, isDay: hour.isDay))
                                .symbolRenderingMode(.multicolor).font(.system(size: 16)).frame(height: 20)
                            Text("\(hour.temperature)°").font(.footnote.weight(.medium))
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
            }
        }
        .card()
    }

    private func agendaCard(_ next: SentAgenda) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(next.upcoming.prefix(3), id: \.start) { event in
                HStack(spacing: 10) {
                    RoundedRectangle(cornerRadius: 2).fill(Color(hex: UInt32(truncatingIfNeeded: event.color))).frame(width: 4, height: 34)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(event.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                        Text(event.when).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
            }
            if next.upcoming.isEmpty {
                Label("No events coming up", systemImage: "calendar").font(.subheadline).foregroundStyle(.secondary)
            }
            if next.todos > 0 {
                Label(String(localized: "\(String(next.todos)) reminders"), systemImage: "checklist")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        }
        .card()
    }
}

/// The weather message last sent to the watch, read back.
struct SentWeather {
    struct Hour { var time: Int, temperature: Int, code: Int, isDay: Bool }
    var place: String, temperature: Int, code: Int, isDay: Bool, high: Int, low: Int
    var hours: [Hour]
    struct Day { var time: Int, code: Int, high: Int, low: Int }
    var days: [Day]

    init?(_ message: Data?) {
        guard let message, let json = try? JSONSerialization.jsonObject(with: message) as? [String: Any],
              let temperature = json["temp"] as? Int else { return nil }
        place = json["place"] as? String ?? ""
        self.temperature = temperature
        code = json["code"] as? Int ?? 0
        isDay = json["day"] as? Bool ?? (json["day"] as? Int).map { $0 != 0 } ?? true
        high = json["hi"] as? Int ?? temperature
        low = json["lo"] as? Int ?? temperature
        let now = Int(Date.now.timeIntervalSince1970) - 3_600
        hours = ((json["hours"] as? [[Any]]) ?? []).compactMap { row -> Hour? in
            guard row.count >= 4, let time = row[0] as? Int, let temp = row[1] as? Int, let code = row[2] as? Int else { return nil }
            return Hour(time: time, temperature: temp, code: code, isDay: (row[3] as? Int ?? 1) != 0)
        }
        .filter { $0.time > now }
        .prefix(6).map { $0 }
        days = ((json["days"] as? [[Any]]) ?? []).compactMap { row -> Day? in
            guard row.count >= 4, let time = row[0] as? Int, let code = row[1] as? Int,
                  let high = row[2] as? Int, let low = row[3] as? Int else { return nil }
            return Day(time: time, code: code, high: high, low: low)
        }
    }

    /// The WMO codes Open-Meteo gives.
    static func symbol(_ code: Int, isDay: Bool) -> String {
        switch code {
        case 0: isDay ? "sun.max.fill" : "moon.stars.fill"
        case 1, 2: isDay ? "cloud.sun.fill" : "cloud.moon.fill"
        case 3: "cloud.fill"
        case 45, 48: "cloud.fog.fill"
        case 51...57: "cloud.drizzle.fill"
        case 61...67: "cloud.rain.fill"
        case 71...77, 85, 86: "cloud.snow.fill"
        case 80...82: "cloud.heavyrain.fill"
        case 95...99: "cloud.bolt.rain.fill"
        default: "cloud.fill"
        }
    }

    static func condition(_ code: Int) -> String {
        switch code {
        case 0: String(localized: "Clear")
        case 1, 2: String(localized: "Partly Cloudy")
        case 3: String(localized: "Cloudy")
        case 45, 48: String(localized: "Fog")
        case 51...57: String(localized: "Drizzle")
        case 61...67: String(localized: "Rain")
        case 71...77, 85, 86: String(localized: "Snow")
        case 80...82: String(localized: "Showers")
        case 95...99: String(localized: "Thunderstorm")
        default: String(localized: "Cloudy")
        }
    }
}

/// The calendar message last sent to the watch, read back.
struct SentAgenda {
    struct Event {
        var title: String, place: String, start: Int, end: Int, isAllDay: Bool, color: Int

        var when: String {
            let start = Date(timeIntervalSince1970: TimeInterval(self.start))
            let day = Calendar.current.isDateInToday(start) ? String(localized: "Today")
                : Calendar.current.isDateInTomorrow(start) ? String(localized: "Tomorrow")
                : start.formatted(.dateTime.weekday(.wide))
            let time = isAllDay ? String(localized: "All day") : start.formatted(date: .omitted, time: .shortened)
            return [day, time, place].filter { !$0.isEmpty }.joined(separator: " • ")
        }
    }
    var upcoming: [Event]
    var todos: Int

    init?(_ message: Data?) {
        guard let message, let json = try? JSONSerialization.jsonObject(with: message) as? [String: Any] else { return nil }
        let now = Int(Date.now.timeIntervalSince1970)
        upcoming = ((json["events"] as? [[Any]]) ?? []).compactMap { row -> Event? in
            guard row.count >= 6, let title = row[0] as? String, let start = row[2] as? Int, let end = row[3] as? Int else { return nil }
            return Event(title: title, place: row[1] as? String ?? "", start: start, end: end,
                         isAllDay: (row[4] as? Int ?? 0) != 0, color: row[5] as? Int ?? 0x5B40C3)
        }
        .filter { $0.end > now }
        todos = (json["todos"] as? [Any])?.count ?? 0
    }
}

/// Last night as the watch tracked it, through the morning after.
struct NightCard: View {
    @ObservedObject var readings: WatchReadings

    var body: some View {
        if let night = readings.latest[.night], night.date.timeIntervalSinceNow > -18 * 3_600 {
            NavigationLink { ReadingHistoryView(kind: .night, readings: readings) } label: {
                VStack(alignment: .leading, spacing: 12) {
                    HStack {
                        Label("Last Night", systemImage: "moon.zzz.fill")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Color(hex: 0xBAAAFF))
                        Spacer()
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                    }
                    HStack(alignment: .top, spacing: 0) {
                        if let hours = night.value("hours") {
                            stat(hours.formatted(.number.precision(.fractionLength(1))), unit: "h", label: String(localized: "Tracked"))
                        }
                        if let sdnn = night.value("sdnn") {
                            stat("\(Int(sdnn))", unit: "ms", label: String(localized: "HRV"))
                        }
                        if let rate = night.value("hr") {
                            stat("\(Int(rate))", unit: "bpm", label: String(localized: "Lowest"))
                        }
                        if let temp = night.value("temp") {
                            stat(temp.formatted(.number.precision(.fractionLength(1))), unit: "°C", label: String(localized: "Wrist"))
                        }
                    }
                }
                .padding(16)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    LinearGradient(colors: [Color(hex: 0x241B4A), Color(hex: 0x161033)], startPoint: .topLeading, endPoint: .bottomTrailing),
                    in: RoundedRectangle(cornerRadius: 20, style: .continuous)
                )
                .foregroundStyle(.white)
                .environment(\.colorScheme, .dark)
            }
            .buttonStyle(.plain)
        }
    }

    private func stat(_ value: String, unit: String, label: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                Text(value).font(.title3.weight(.semibold)).monospacedDigit()
                Text(unit).font(.caption).foregroundStyle(.secondary)
            }
            Text(label).font(.caption).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The watch in one row, at the top of the Watch tab: its face, name, model and storage.
struct WatchSummary: View {
    @EnvironmentObject private var link: WatchLink
    @EnvironmentObject private var companion: Companion

    var body: some View {
        HStack(spacing: 14) {
            WatchFace(
                battery: link.watch?.battery, isCharging: link.watch?.isCharging ?? false,
                steps: link.archive.today(.steps), goal: companion.stepGoal, isConnected: link.link == .connected
            )
            .frame(width: 74, height: 74)
            VStack(alignment: .leading, spacing: 4) {
                Text(link.watch?.name ?? "Galaxy Watch").font(.headline)
                Text(about).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                if let free = link.details?.freeMB, let total = link.details?.totalMB, total > 0 {
                    ProgressView(value: Double(total - free), total: Double(total)).tint(Elo.tint)
                    Text("\(Self.size(free)) free of \(Self.size(total))").font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .padding(.vertical, 6)
    }

    private var about: String {
        [link.details?.model, link.details?.android.map { "Android \($0)" }, link.watch?.battery.map { "\($0)%" }]
            .compactMap { $0 }.joined(separator: " • ")
    }

    static func size(_ megabytes: Int) -> String {
        (Int64(megabytes) * 1_048_576).formatted(.byteCount(style: .file))
    }
}

/// The days ahead, as sent to the watch.
struct ForecastView: View {
    let weather: SentWeather

    var body: some View {
        List {
            Section {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(weather.temperature)°").font(.system(size: 52, weight: .semibold, design: .rounded))
                        Text(SentWeather.condition(weather.code)).font(.headline)
                        Text("High \(String(weather.high))° • Low \(String(weather.low))°").font(.subheadline).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Image(systemName: SentWeather.symbol(weather.code, isDay: weather.isDay))
                        .symbolRenderingMode(.multicolor).font(.system(size: 54))
                }
                .padding(.vertical, 6)
            }
            if !weather.days.isEmpty {
                let lowest = weather.days.map(\.low).min() ?? 0, highest = weather.days.map(\.high).max() ?? 1
                Section("Next Days") {
                    ForEach(weather.days, id: \.time) { day in
                        HStack(spacing: 12) {
                            Text(Self.name(day.time)).frame(width: 64, alignment: .leading)
                            Image(systemName: SentWeather.symbol(day.code, isDay: true))
                                .symbolRenderingMode(.multicolor).frame(width: 28)
                            Text("\(day.low)°").foregroundStyle(.secondary).monospacedDigit().frame(width: 34, alignment: .trailing)
                            TemperatureBar(low: day.low, high: day.high, lowest: lowest, highest: highest)
                            Text("\(day.high)°").monospacedDigit().frame(width: 34, alignment: .leading)
                        }
                    }
                }
            }
        }
        .navigationTitle(weather.place.isEmpty ? String(localized: "Weather") : weather.place)
    }

    private static func name(_ time: Int) -> String {
        let date = Date(timeIntervalSince1970: TimeInterval(time))
        return Calendar.current.isDateInToday(date) ? String(localized: "Today") : date.formatted(.dateTime.weekday(.abbreviated))
    }
}

/// Where a day's low and high fall between the coolest and warmest of the days shown.
private struct TemperatureBar: View {
    let low: Int, high: Int, lowest: Int, highest: Int

    var body: some View {
        GeometryReader { geometry in
            let span = CGFloat(max(highest - lowest, 1))
            let start = CGFloat(low - lowest) / span * geometry.size.width
            let end = CGFloat(high - lowest) / span * geometry.size.width
            ZStack(alignment: .leading) {
                Capsule().fill(.quaternary)
                Capsule()
                    .fill(LinearGradient(colors: [Color(hex: 0x6CEACA), Color(hex: 0xF2B84B)], startPoint: .leading, endPoint: .trailing))
                    .frame(width: max(end - start, 6))
                    .offset(x: start)
            }
        }
        .frame(height: 6)
    }
}
