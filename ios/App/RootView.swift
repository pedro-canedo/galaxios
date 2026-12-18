import SwiftUI

struct RootView: View {
    @EnvironmentObject private var companion: Companion
    @EnvironmentObject private var link: WatchLink
    @AppStorage("welcomed") private var welcomed = false
    @State private var showsWelcome = false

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
        .background {
            Color.clear.sheet(item: $companion.quickMeasure, onDismiss: {
                if companion.readings.closedOnWatch == nil { companion.closeMeasurement() }
                companion.readings.result = nil
            }) { kind in
                MeasuringSheet(readings: companion.readings, kind: kind)
            }
        }
        .background {
            // A second full-screen cover on the TabView would clash with the camera's
            Color.clear.fullScreenCover(isPresented: $showsWelcome) {
                WelcomeView {
                    welcomed = true
                    showsWelcome = false
                }
                .environmentObject(link)
                .environmentObject(companion)
            }
        }
        .onAppear {
            // Someone updating Elo with a watch already paired never sees it
            if link.watch != nil { welcomed = true }
            #if DEBUG
            if Demo.isOn { return }
            #endif
            showsWelcome = !welcomed
        }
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

    var body: some View {
        NavigationStack {
            List {
                Section {
                    NavigationLink { WatchDetailsView() } label: { WatchSummary() }
                }
                Section {
                    NavigationLink { FindWatchView() } label: {
                        LabeledContent {
                            if link.place.isLeftBehind { Text("Left Behind").foregroundStyle(Elo.attention) }
                        } label: {
                            IconLabel("Find My Watch", symbol: "applewatch.radiowaves.left.and.right", color: Elo.tint)
                        }
                    }
                    Toggle(isOn: doNotDisturb) {
                        IconLabel("Do Not Disturb on Watch", symbol: "moon.fill", color: Elo.tint)
                    }
                    .disabled(!link.canTalk || !companion.canSetDoNotDisturb)
                    Button { companion.showsCamera = true } label: {
                        IconLabel("Camera for Watch", symbol: "camera.fill", color: Elo.tint)
                    }
                    .disabled(!link.canTalk)
                } footer: { Text(controlsNote) }

                Section {
                    NavigationLink { WatchDisplayView() } label: {
                        IconLabel("Display & Sound", symbol: "sun.max.fill", color: Elo.tint)
                    }
                    .disabled(!link.canTalk)
                    NavigationLink { AlertsView() } label: {
                        IconLabel("Alerts", symbol: "bell", color: Elo.tint)
                    }
                    NavigationLink { GoalsView() } label: {
                        IconLabel("Zones & Goals", symbol: "target", color: Elo.tint)
                    }
                    NavigationLink { WatchAlarmsView() } label: {
                        IconLabel("Alarms on Watch", symbol: "alarm.fill", color: Elo.tint)
                    }
                    .disabled(!link.canTalk)
                    NavigationLink { WatchAppsView(apps: companion.watchApps) } label: {
                        IconLabel("Apps on Watch", symbol: "square.grid.2x2.fill", color: Elo.tint)
                    }
                    .disabled(!link.canTalk)
                    NavigationLink { MusicToWatchView(music: companion.music) } label: {
                        IconLabel("Music to Watch", symbol: "music.note", color: Elo.tint)
                    }
                    .disabled(!link.canTalk)
                    NavigationLink { ShortcutsEditor(shortcuts: companion.shortcuts) } label: {
                        IconLabel("Shortcuts on Watch", symbol: "bolt.fill", color: Elo.tint)
                    }
                } header: {
                    Text("Settings")
                }

                Section {
                    WeatherRow(weather: companion.weather)
                    AgendaRow(agenda: companion.agenda)
                    NavigationLink { FaithView(faith: companion.faith) } label: {
                        IconLabel("Verse and Prayer Times", symbol: "book.closed.fill", color: Elo.tint)
                    }
                } header: {
                    Text("Show on Watch")
                } footer: {
                    Text("Weather sends your approximate location to Open-Meteo.com. Calendar and Reminders only go to your watch.")
                }

                Section {
                    NavigationLink { HealthView() } label: {
                        LabeledContent {
                            HealthState(health: link.health)
                        } label: {
                            IconLabel("Apple Health", symbol: "heart", color: Elo.tint)
                        }
                    }
                    NavigationLink { ShareView() } label: {
                        IconLabel("Share with Watch", symbol: "square.and.arrow.up", color: Elo.tint)
                    }
                    NavigationLink { DataView() } label: {
                        IconLabel("Data", symbol: "externaldrive", color: Elo.tint)
                    }
                    NavigationLink { AboutView() } label: {
                        IconLabel("About Elo", symbol: "info.circle", color: Elo.tint)
                    }
                } header: {
                    Text(verbatim: "Elo")
                }
            }
            .navigationTitle("Watch")
        }
    }

    private var doNotDisturb: Binding<Bool> {
        Binding(get: { companion.watchDoNotDisturb ?? false }, set: { companion.setDoNotDisturb($0) })
    }

    private var controlsNote: String {
        if link.link != .connected { return String(localized: "Your watch isn't connected right now.") }
        if !link.canTalk { return String(localized: "Update Elo on your watch to use these.") }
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

/// The verse and prayer times, on a screen of their own.
private struct FaithView: View {
    @ObservedObject var faith: FaithService

    var body: some View {
        List { FaithSection(faith: faith) }
            .navigationTitle("Verse and Prayer Times")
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
        var text = String(localized: "Off unless you turn them on. The verse, in Arabic and English, shows on your watch and in the Verse widget; it comes from AlQuran Cloud.")
        text += " " + String(localized: "Prayer times are worked out on this iPhone, for the Prayer Times widget.")
        if !faith.settings.place.isEmpty { text += " " + String(localized: "Place: \(faith.settings.place)") }
        return text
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
