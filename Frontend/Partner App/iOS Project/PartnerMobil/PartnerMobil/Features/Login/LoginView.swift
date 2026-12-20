import SwiftUI

/// MP01 · Sign in with email and password.
struct LoginView: View {
    @Environment(AppModel.self) private var model
    @State private var email = ""
    @State private var password = ""
    @State private var showsPassword = false
    @State private var isSubmitting = false
    @State private var errorMessage: String?
    @FocusState private var focus: Field?

    private enum Field { case email, password }

    private var canSubmit: Bool {
        email.contains("@") && !password.isEmpty && !isSubmitting
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Spacer(minLength: 80)
                PageTitle(title: String(localized: "Welcome back"),
                          subtitle: String(localized: "Sign in with your business email and password."))

                if let notice = model.notice {
                    ErrorBanner(message: notice)
                }

                LabeledField(label: String(localized: "Email address")) {
                    TextField("name@business.com", text: $email)
                        .textContentType(.username)
                        .keyboardType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.next)
                        .focused($focus, equals: .email)
                        .onSubmit { focus = .password }
                        .fieldStyle()
                }

                LabeledField(label: String(localized: "Password")) {
                    HStack {
                        Group {
                            if showsPassword {
                                TextField("Enter your password", text: $password)
                            } else {
                                SecureField("Enter your password", text: $password)
                            }
                        }
                        .textContentType(.password)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.go)
                        .focused($focus, equals: .password)
                        .onSubmit { submit() }

                        Button(showsPassword ? String(localized: "Hide") : String(localized: "Show")) {
                            showsPassword.toggle()
                        }
                        .font(.subheadline.weight(.semibold))
                        .frame(minWidth: 44, minHeight: 44)
                    }
                    .fieldStyle()
                }

                HStack {
                    Spacer()
                    NavigationLink("Forgot password?") { ForgotPasswordView() }
                        .font(.subheadline.weight(.semibold))
                        .frame(minHeight: 44)
                }

                if let errorMessage {
                    ErrorBanner(message: errorMessage)
                }

                Button {
                    submit()
                } label: {
                    if isSubmitting { ProgressView().tint(.white) } else { Text("Sign in") }
                }
                .buttonStyle(PrimaryButtonStyle())
                .disabled(!canSubmit)

                NavigationLink("I have an invitation") { TokenPasswordView(mode: .activate) }
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
            .padding(20)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Palette.background)
    }

    private func submit() {
        guard canSubmit else { return }
        isSubmitting = true
        errorMessage = nil
        Task {
            defer { isSubmitting = false }
            do {
                try await model.signIn(email: email.trimmingCharacters(in: .whitespaces), password: password)
            } catch {
                errorMessage = ErrorText.message(for: error)
            }
        }
    }
}

/// MP02 · The backend sends no email, so the manager shares a reset link instead.
struct ForgotPasswordView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                PageTitle(title: String(localized: "Forgot password"),
                          subtitle: String(localized: "Ask your store manager for a password reset link. The link works once and expires in 24 hours."))
                VStack(alignment: .leading, spacing: 8) {
                    Label("Your manager opens Staff and taps Reset password.", systemImage: "1.circle")
                    Label("They send you the reset link or code.", systemImage: "2.circle")
                    Label("Paste it here and choose a new password.", systemImage: "3.circle")
                }
                .font(.subheadline)
                .foregroundStyle(Palette.ink)
                .card()

                NavigationLink {
                    TokenPasswordView(mode: .reset)
                } label: {
                    Text("I have a reset link")
                }
                .buttonStyle(PrimaryButtonStyle())
            }
            .padding(20)
        }
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// New password with a token from a reset link, or account activation from an invitation.
struct TokenPasswordView: View {
    enum Mode { case reset, activate }

    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let mode: Mode

    @State private var link = ""
    @State private var name = ""
    @State private var password = ""
    @State private var confirmation = ""
    @State private var isSubmitting = false
    @State private var errorMessage: String?
    @State private var doneEmail: String?

    private var token: String {
        let trimmed = link.trimmingCharacters(in: .whitespacesAndNewlines)
        if let hash = trimmed.lastIndex(of: "#") { return String(trimmed[trimmed.index(after: hash)...]) }
        return trimmed
    }

    private var passwordTooShort: Bool { !password.isEmpty && password.count < 12 }
    private var mismatch: Bool { !confirmation.isEmpty && confirmation != password }
    private var canSubmit: Bool {
        !token.isEmpty && password.count >= 12 && password == confirmation && !isSubmitting
            && (mode == .reset || !name.trimmingCharacters(in: .whitespaces).isEmpty)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                PageTitle(
                    title: mode == .reset ? String(localized: "Set a new password") : String(localized: "Activate your account"),
                    subtitle: mode == .reset
                        ? String(localized: "Paste the reset link from your manager.")
                        : String(localized: "Paste the invitation link from your manager."))

                if let doneEmail {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("All set. Sign in as \(doneEmail).").font(.headline).foregroundStyle(Palette.ink)
                        Button("Back to sign in") { dismiss() }.buttonStyle(PrimaryButtonStyle())
                    }
                    .card()
                } else {
                    LabeledField(label: String(localized: "Link or code")) {
                        TextField("https://…#code", text: $link)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .fieldStyle()
                    }
                    if mode == .activate {
                        LabeledField(label: String(localized: "Full name")) {
                            TextField("Name Surname", text: $name)
                                .textContentType(.name)
                                .fieldStyle()
                        }
                    }
                    LabeledField(label: String(localized: "New password")) {
                        SecureField("At least 12 characters", text: $password)
                            .textContentType(.newPassword)
                            .fieldStyle(invalid: passwordTooShort)
                    }
                    if passwordTooShort {
                        Text("Use at least 12 characters.").font(.footnote).foregroundStyle(Palette.danger)
                    }
                    LabeledField(label: String(localized: "Repeat password")) {
                        SecureField("Repeat the new password", text: $confirmation)
                            .textContentType(.newPassword)
                            .fieldStyle(invalid: mismatch)
                    }
                    if mismatch {
                        Text("Passwords do not match.").font(.footnote).foregroundStyle(Palette.danger)
                    }
                    if let errorMessage { ErrorBanner(message: errorMessage) }

                    Button {
                        submit()
                    } label: {
                        if isSubmitting { ProgressView().tint(.white) } else { Text("Save password") }
                    }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(!canSubmit)
                }
            }
            .padding(20)
        }
        .navigationBarTitleDisplayMode(.inline)
    }

    private func submit() {
        isSubmitting = true
        errorMessage = nil
        Task {
            defer { isSubmitting = false }
            do {
                let response: EmailResponse
                switch mode {
                case .reset:
                    response = try await model.api.post(EmailResponse.self, "partner/auth/reset",
                                                        body: ResetBody(token: token, password: password),
                                                        authorized: false)
                case .activate:
                    response = try await model.api.post(EmailResponse.self, "partner/auth/activate",
                                                        body: ActivateBody(token: token,
                                                                           name: name.trimmingCharacters(in: .whitespaces),
                                                                           password: password),
                                                        authorized: false)
                }
                password = ""
                confirmation = ""
                doneEmail = response.email ?? ""
            } catch {
                errorMessage = ErrorText.message(for: error)
            }
        }
    }

    private struct ResetBody: Encodable { let token: String; let password: String }
    private struct ActivateBody: Encodable { let token: String; let name: String; let password: String }
    private struct EmailResponse: Decodable { let email: String? }
}
