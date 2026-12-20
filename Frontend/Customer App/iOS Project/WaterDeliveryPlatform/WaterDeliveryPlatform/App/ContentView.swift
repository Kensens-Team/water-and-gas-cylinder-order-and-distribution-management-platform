//
//  ContentView.swift
//  WaterDeliveryPlatform
//
//  Created by Berat Sakarya on 17.12.2026.
//

import SwiftUI

struct ContentView: View {
    @State private var showsLaunch = true
    var usesPreviewData = false

    var body: some View {
        Group {
            if showsLaunch {
                CustomerLaunchScreen()
                    .task {
                        do {
                            try await Task.sleep(for: .milliseconds(650))
                            showsLaunch = false
                        } catch is CancellationError {
                            return
                        } catch {
                            showsLaunch = false
                        }
                    }
            } else {
                CustomerAccessFlow(
                    api: usesPreviewData ? nil : CustomerAPI.configured(),
                    usesPreviewData: usesPreviewData
                )
            }
        }
        .preferredColorScheme(.light)
    }
}

private struct CustomerLaunchScreen: View {
    var body: some View {
        Color.white
            .ignoresSafeArea()
            .statusBarHidden()
    }
}

#Preview("C00 · Launch") {
    CustomerLaunchScreen()
}

#Preview("Müşteri akışı") {
    ContentView(usesPreviewData: true).environment(\.locale, Locale(identifier: "tr"))
}
