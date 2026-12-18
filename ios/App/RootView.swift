import SwiftUI

struct RootView: View {
    @EnvironmentObject private var companion: Companion

    var body: some View {
        TabView {
            HomeView()
                .tabItem { Label("Home", systemImage: "house") }
            NavigationStack { MeasureView(readings: companion.readings) }
                .tabItem { Label("Measurements", systemImage: "waveform.path.ecg") }
            WorkoutsView()
                .tabItem { Label("Workouts", systemImage: "figure.run") }
            ControlsView()
                .tabItem { Label("Watch", systemImage: "applewatch") }
        }
        .fullScreenCover(isPresented: $companion.showsCamera) {
            RemoteCameraView(camera: companion.camera) { companion.showsCamera = false }
        }
        .overlay(alignment: .top) { FindingBanner(finder: companion.finder) }
    }
}

/// On top of everything while the iPhone rings for the watch.
private struct FindingBanner: View {
    @ObservedObject var finder: PhoneFinder

    var body: some View {
        if finder.isRinging {
            HStack(spacing: 12) {
                Image(systemName: "iphone.radiowaves.left.and.right").font(.title2)
                Text("Found Your iPhone?").font(.headline)
                Spacer()
                Button("Stop") { finder.stop() }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).tint(Elo.action)
            }
            .padding(14)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
            .padding(.horizontal)
            .shadow(color: .black.opacity(0.15), radius: 12, y: 4)
        }
    }
}

/// What the iPhone does for the watch, and the other way round.
struct ControlsView: View {
    @EnvironmentObject private var companion: Companion
    @EnvironmentObject private var link: WatchLink
    @State private var alertsAllowed = true

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button {
                        companion.findWatch(!companion.isWatchRinging)
                    } label: {
                        IconLabel(
                            companion.isWatchRinging ? "Stop Sound" : "Find My Watch",
                            symbol: "applewatch.radiowaves.left.and.right", color: Elo.confirm
                        )
                    }
                    Toggle(isOn: doNotDisturb) {
                        IconLabel("Do Not Disturb on Watch", symbol: "moon.fill", color: Elo.tint)
                    }
                    .disabled(!companion.canSetDoNotDisturb)
                    Button { companion.showsCamera = true } label: {
                        IconLabel("Camera for Watch", symbol: "camera.fill", color: .gray)
                    }
                    NavigationLink { WatchDisplayView() } label: {
                        IconLabel("Display & Sound", symbol: "sun.max.fill", color: Elo.tint)
                    }
                    NavigationLink { WatchAlarmsView() } label: {
                        IconLabel("Alarms on Watch", symbol: "alarm.fill", color: Elo.attention)
                    }
                    NavigationLink { WatchAppsView(apps: companion.watchApps) } label: {
                        IconLabel("Apps on Watch", symbol: "square.grid.2x2.fill", color: .gray)
                    }
                    NavigationLink { MusicToWatchView(music: companion.music) } label: {
                        IconLabel("Music to Watch", symbol: "music.note", color: Elo.attention)
                    }
                } footer: { Text(controlsNote) }
                .disabled(!link.canTalk)

                Section {
                    NavigationLink { WatchPlaceView(place: link.place) } label: {
                        LabeledContent {
                            if link.place.isLeftBehind { Text("Left Behind").foregroundStyle(Elo.attention) }
                        } label: {
                            IconLabel("Where You Left It", symbol: "mappin.and.ellipse", color: Elo.attention)
                        }
                    }
                }

                Section {
                    WeatherRow(weather: companion.weather)
                    AgendaRow(agenda: companion.agenda)
                } header: {
                    Text("Show on Watch")
                } footer: {
                    Text("Weather sends your approximate location to Open-Meteo.com. Calendar and Reminders only go to your watch.")
                }

                Section {
                    NavigationLink { ShortcutsEditor(shortcuts: companion.shortcuts) } label: {
                        IconLabel("Shortcuts on Watch", symbol: "bolt.fill", color: Elo.tint)
                    }
                } footer: {
                    Text("Run your shortcuts from the watch.")
                }

                FaithSection(faith: companion.faith)

                Section {
                    Stepper(value: $companion.stepGoal, in: 1000...50_000, step: 500) {
                        LabeledContent("Daily Steps", value: companion.stepGoal.formatted())
                    }
                } header: {
                    Text("Goal")
                }

                Section {
                    Toggle(isOn: $companion.batteryAlerts) {
                        IconLabel("Watch Battery", symbol: "battery.25percent", color: Elo.confirm)
                    }
                    Toggle(isOn: $companion.goalAlerts) {
                        IconLabel("Step Goal", symbol: "figure.walk", color: Elo.attention)
                    }
                    if !alertsAllowed {
                        Button("Allow Notifications") {
                            Task {
                                if await !Alerts.ask(), let url = URL(string: UIApplication.openNotificationSettingsURLString) {
                                    await UIApplication.shared.open(url)
                                }
                                alertsAllowed = await Alerts.areAllowed()
                            }
                        }
                    }
                } header: {
                    Text("Alerts")
                } footer: {
                    Text(alertsAllowed
                        ? "When the watch's battery is low or full, and when you reach your goal."
                        : "Notifications are off for Elo. Find iPhone and the camera need them too.")
                }

                Section {
                    Stepper(value: $companion.maxHeartRate, in: 140...220) {
                        LabeledContent("Maximum Heart Rate", value: "\(companion.maxHeartRate) bpm")
                    }
                } header: {
                    Text("Heart Rate Zones")
                } footer: {
                    Text("A common estimate is 220 minus your age.")
                }

                Section {
                    NavigationLink { WatchDetailsView() } label: {
                        IconLabel(String(localized: "About \(link.watch?.name ?? String(localized: "Your Watch"))"), symbol: "info", color: Elo.tint)
                    }
                    ExportRow()
                } footer: {
                    Text("Workouts as GPX files, and the last 30 days of health data as a table.")
                }
            }
            .navigationTitle("Watch")
            .task { alertsAllowed = await Alerts.areAllowed() }
        }
    }

    private var doNotDisturb: Binding<Bool> {
        Binding(get: { companion.watchDoNotDisturb ?? false }, set: { companion.setDoNotDisturb($0) })
    }

    private var controlsNote: String {
        if link.link != .connected { return "Your watch isn't connected right now." }
        if !link.canTalk { return "Update Elo on your watch to use these." }
        if !companion.canSetDoNotDisturb {
            return String(localized: "For Do Not Disturb, run install-watch.ps1 again, or allow Elo under Do Not Disturb access on the watch.")
        }
        return String(localized: "To silence the watch with your iPhone, add the Galaxy Watch filter to a Focus in Settings.")
    }
}

/// A row with a symbol on a colored square, as in Settings.
struct IconLabel: View {
    let title: String, symbol: String, color: Color

    init(_ title: String, symbol: String, color: Color) {
        (self.title, self.symbol, self.color) = (title, symbol, color)
    }

    var body: some View {
        Label {
            // Titles come in English and are looked up in the user's language
            Text(LocalizedStringKey(title)).foregroundStyle(Color.primary)
        } icon: {
            // Elo draws line symbols in its tint, without a colored badge
            Image(systemName: symbol.replacingOccurrences(of: ".fill", with: ""))
                .font(.system(size: 17, weight: .regular))
                .foregroundStyle(Elo.tint)
                .frame(width: 29, height: 29)
        }
    }
}

private struct WeatherRow: View {
    @EnvironmentObject private var companion: Companion
    @ObservedObject var weather: WeatherService

    var body: some View {
        Toggle(isOn: Binding(get: { weather.isOn }, set: { companion.setWeather($0) })) {
            IconLabel("Weather", symbol: "cloud.sun.fill", color: Elo.tint)
            if let note { Text(note).font(.footnote).foregroundStyle(.secondary) }
        }
    }

    private var note: String? {
        switch weather.problem {
        case .notAllowed: String(localized: "Allow location for Elo in Settings.")
        case .noLocation: String(localized: "Your location isn't known yet.")
        case .noConnection: String(localized: "The forecast couldn't be loaded.")
        case nil: nil
        }
    }
}

private struct AgendaRow: View {
    @EnvironmentObject private var companion: Companion
    @ObservedObject var agenda: AgendaService

    var body: some View {
        Toggle(isOn: Binding(get: { agenda.isOn }, set: { on in Task { await companion.setAgenda(on) } })) {
            IconLabel("Calendar and Reminders", symbol: "calendar", color: Elo.attention)
            if agenda.isDenied {
                Text("Allow calendars for Elo in Settings.").font(.footnote).foregroundStyle(.secondary)
            }
        }
    }
}

/// Off unless someone turns it on: not everyone wants it.
private struct FaithSection: View {
    @ObservedObject var faith: FaithService

    var body: some View {
        Section {
            Toggle(isOn: Binding(get: { faith.settings.verseOn }, set: { faith.setVerse($0) })) {
                IconLabel("Verse of the Day", symbol: "book.closed.fill", color: Elo.tint)
            }
            Toggle(isOn: Binding(get: { faith.settings.prayersOn }, set: { faith.setPrayers($0) })) {
                IconLabel("Prayer Times", symbol: "moon.stars.fill", color: Elo.tint)
                if faith.locationDenied {
                    Text("Allow location for Elo in Settings.").font(.footnote).foregroundStyle(.secondary)
                }
            }
            if faith.settings.prayersOn {
                Picker("Method", selection: Binding(get: { faith.settings.method }, set: { faith.setMethod($0) })) {
                    ForEach(PrayerMethod.allCases) { Text($0.name).tag($0) }
                }
                Toggle("Later Asr (Hanafi)", isOn: Binding(get: { faith.settings.laterAsr }, set: { faith.setLaterAsr($0) }))
                if let day = PrayerDay(on: .now, settings: faith.settings) {
                    ForEach(day.times, id: \.self) { time in
                        LabeledContent(time.name.title, value: time.date.formatted(date: .omitted, time: .shortened))
                    }
                } else {
                    Text("Finding where you are…").foregroundStyle(.secondary)
                }
            }
        } header: {
            Text("Islamic")
        } footer: {
            Text(footer)
        }
    }

    private var footer: String {
        var text = "Off unless you turn them on. The verse, in Arabic and English, shows on your watch and in the Verse widget; it comes from AlQuran Cloud. "
        text += "Prayer times are worked out on this iPhone, for the Prayer Times widget"
        if !faith.settings.place.isEmpty { text += ", in \(faith.settings.place)" }
        return text + "."
    }
}

/// Which shortcuts the watch shows. iOS has no list of them for apps, so they're typed by name.
private struct ShortcutsEditor: View {
    @ObservedObject var shortcuts: ShortcutRunner
    @State private var name = ""

    var body: some View {
        List {
            Section {
                ForEach(shortcuts.names, id: \.self) { name in
                    Label(name, systemImage: "bolt.fill")
                }
                .onDelete { shortcuts.names.remove(atOffsets: $0) }
                .onMove { shortcuts.names.move(fromOffsets: $0, toOffset: $1) }
                HStack {
                    TextField("Shortcut Name", text: $name)
                        .submitLabel(.done)
                        .onSubmit(add)
                    Button("Add", action: add).disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            } footer: {
                Text("Type each name exactly as it is in the Shortcuts app. A shortcut runs straight away while Elo is open; otherwise the iPhone shows a notification, and tapping it runs the shortcut.")
            }
        }
        .navigationTitle("Shortcuts on Watch")
        .toolbar { EditButton() }
    }

    private func add() {
        shortcuts.add(name)
        name = ""
    }
}
