//
//  OnboardingView.swift
//  WaterDeliveryPlatform
//
//  Created by Berat Sakarya on 17.12.2026.
//

import SwiftUI

struct OnboardingView: View {
    var onStart: () -> Void = {}
    private let navy = Color("OnboardingTitle")
    private let secondary = Color("OnboardingSecondary")
    private let blue = Color("OnboardingButton")

    var body: some View {
        GeometryReader { geometry in
            let width = min(geometry.size.width - 40, 420)

            ScrollView {
                VStack(spacing: 0) {
                    Image("OnboardingHero")
                        .resizable()
                        .scaledToFill()
                        .frame(width: width, height: width * 340 / 353)
                        .clipShape(RoundedRectangle(cornerRadius: 28))
                        .accessibilityHidden(true)

                    VStack(spacing: 14) {
                        Text("onboarding.title")
                            .font(.system(size: 36, weight: .bold))
                            .foregroundStyle(navy)
                            .accessibilityAddTraits(.isHeader)

                        Text("onboarding.subtitle")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(secondary)
                            .frame(maxWidth: 310)
                    }
                    .multilineTextAlignment(.center)
                    .padding(.top, 42)

                    Spacer(minLength: 32)

                    Button(action: onStart) {
                        Text("onboarding.start")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity, minHeight: 54)
                            .background(blue, in: RoundedRectangle(cornerRadius: 14))
                    }
                    .buttonStyle(.plain)
                }
                .frame(width: width)
                .padding(.top, 42)
                .padding(.bottom, 12)
                .frame(minHeight: geometry.size.height)
                .frame(maxWidth: .infinity)
            }
            .scrollIndicators(.hidden)
        }
        .background(Color.white.ignoresSafeArea())
        .preferredColorScheme(.light)
    }
}

#Preview("C01 · Türkçe") {
    OnboardingView()
        .environment(\.locale, Locale(identifier: "tr"))
}
