/*
 * Copyright 2019-2024 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package im.vector.app.features.onboarding.ftueauth

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.autofill.HintConstants
import androidx.core.text.isDigitsOnly
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.airbnb.mvrx.withState
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import im.vector.app.core.extensions.hideKeyboard
import im.vector.app.core.extensions.hidePassword
import im.vector.app.databinding.FragmentLoginBinding
import im.vector.app.features.login.LoginMode
import im.vector.app.features.login.ServerType
import im.vector.app.features.login.SignMode
import im.vector.app.features.onboarding.OnboardingAction
import im.vector.app.features.onboarding.OnboardingViewState
import im.vector.lib.strings.CommonStrings
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import org.matrix.android.sdk.api.failure.isInvalidPassword
import org.matrix.android.sdk.api.failure.isInvalidUsername
import org.matrix.android.sdk.api.failure.isLoginEmailUnknown
import org.matrix.android.sdk.api.failure.isRegistrationDisabled
import org.matrix.android.sdk.api.failure.isUsernameInUse
import org.matrix.android.sdk.api.failure.isWeakPassword
import reactivecircus.flowbinding.android.widget.textChanges

@AndroidEntryPoint
class FtueAuthLoginFragment :
        AbstractSSOFtueAuthFragment<FragmentLoginBinding>() {

    private var isSignupMode = false
    private var isNumericOnlyUserIdForbidden = false

    override fun getBinding(inflater: LayoutInflater, container: ViewGroup?): FragmentLoginBinding {
        return FragmentLoginBinding.inflate(inflater, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Начальное состояние: показываем загрузку, скрываем контент
        views.loginContentGroup.isVisible = false
        views.loginProgressBar.isVisible = true

        setupSubmitButton()

        views.loginCreateAccount.setOnClickListener {
            viewModel.handle(OnboardingAction.UpdateSignMode(SignMode.SignUp))
        }

        views.passwordField.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit()
                return@setOnEditorActionListener true
            }
            return@setOnEditorActionListener false
        }
    }

    override fun updateWithState(state: OnboardingViewState) {
        // Проверяем, готовы ли данные с сервера
        val isServerDataReady = state.selectedHomeserver.userFacingUrl != null &&
                state.selectedHomeserver.preferredLoginMode != LoginMode.Unknown

        // Управляем видимостью загрузчика и контента
        views.loginProgressBar.isVisible = !isServerDataReady || state.isLoading
        views.loginContentGroup.isVisible = isServerDataReady && !state.isLoading

        // Если данные не готовы, ничего не делаем дальше
        if (!isServerDataReady) {
            return
        }

        // Устанавливаем режим входа по умолчанию (SignIn), если он еще не выбран
        if (state.signMode == SignMode.Unknown) {
            viewModel.handle(OnboardingAction.UpdateSignMode(SignMode.SignIn))
        }

        isSignupMode = state.signMode == SignMode.SignUp
        isNumericOnlyUserIdForbidden = state.serverType == ServerType.MatrixOrg

        setupAutoFill(state)
        setupButtons(state)

        if (state.isLoading) {
            // Ensure password is hidden
            views.passwordField.hidePassword()
        }
    }

    private fun setupAutoFill(state: OnboardingViewState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            when (state.signMode) {
                SignMode.Unknown -> return // Еще не готово
                SignMode.SignUp -> {
                    views.loginField.setAutofillHints(HintConstants.AUTOFILL_HINT_NEW_USERNAME)
                    views.passwordField.setAutofillHints(HintConstants.AUTOFILL_HINT_NEW_PASSWORD)
                }
                SignMode.SignIn,
                SignMode.SignInWithMatrixId -> {
                    views.loginField.setAutofillHints(HintConstants.AUTOFILL_HINT_USERNAME)
                    views.passwordField.setAutofillHints(HintConstants.AUTOFILL_HINT_PASSWORD)
                }
            }
        }
    }

    private fun setupButtons(state: OnboardingViewState) {
        views.loginSubmit.text = getString(
                when (state.signMode) {
                    SignMode.Unknown -> return // Еще не готово
                    SignMode.SignUp -> CommonStrings.login_signup_submit
                    SignMode.SignIn,
                    SignMode.SignInWithMatrixId -> CommonStrings.login_signin
                }
        )
    }

    private fun submit() {
        withState(viewModel) { state ->
            cleanupUi()

            val login = views.loginField.text.toString()
            val password = views.passwordField.text.toString()

            var error = 0
            if (login.isEmpty()) {
                views.loginFieldTil.error = getString(
                        if (isSignupMode) CommonStrings.error_empty_field_choose_user_name
                        else CommonStrings.error_empty_field_enter_user_name
                )
                error++
            }
            if (isSignupMode && isNumericOnlyUserIdForbidden && login.isDigitsOnly()) {
                views.loginFieldTil.error = getString(CommonStrings.error_forbidden_digits_only_username)
                error++
            }
            if (password.isEmpty()) {
                views.passwordFieldTil.error = getString(
                        if (isSignupMode) CommonStrings.error_empty_field_choose_password
                        else CommonStrings.error_empty_field_your_password
                )
                error++
            }

            if (error == 0) {
                val initialDeviceName = getString(CommonStrings.login_default_session_public_name)
                viewModel.handle(state.signMode.toAuthenticateAction(login, password, initialDeviceName))
            }
        }
    }

    private fun cleanupUi() {
        views.loginSubmit.hideKeyboard()
        views.loginFieldTil.error = null
        views.passwordFieldTil.error = null
    }

    private fun setupSubmitButton() {
        views.loginSubmit.setOnClickListener { submit() }
        combine(
                views.loginField.textChanges().map { it.trim().isNotEmpty() },
                views.passwordField.textChanges().map { it.isNotEmpty() }
        ) { isLoginNotEmpty, isPasswordNotEmpty ->
            isLoginNotEmpty && isPasswordNotEmpty
        }
                .onEach {
                    views.loginFieldTil.error = null
                    views.passwordFieldTil.error = null
                    views.loginSubmit.isEnabled = it
                }
                .launchIn(viewLifecycleOwner.lifecycleScope)
    }

    override fun resetViewModel() {
        viewModel.handle(OnboardingAction.ResetAuthenticationAttempt)
    }

    override fun onError(throwable: Throwable) {
        // Trick to display the error without text.
        views.loginFieldTil.error = " "
        when {
            throwable.isUsernameInUse() || throwable.isInvalidUsername() -> {
                views.loginFieldTil.error = errorFormatter.toHumanReadable(throwable)
            }
            throwable.isLoginEmailUnknown() -> {
                views.loginFieldTil.error = getString(CommonStrings.login_login_with_email_error)
            }
            throwable.isInvalidPassword() && spaceInPassword() -> {
                views.passwordFieldTil.error = getString(CommonStrings.auth_invalid_login_param_space_in_password)
            }
            throwable.isWeakPassword() || throwable.isInvalidPassword() -> {
                views.passwordFieldTil.error = errorFormatter.toHumanReadable(throwable)
            }
            isSignupMode && throwable.isRegistrationDisabled() -> {
                MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(CommonStrings.dialog_title_error)
                        .setMessage(getString(CommonStrings.login_registration_disabled))
                        .setPositiveButton(CommonStrings.ok, null)
                        .show()
            }
            else -> {
                super.onError(throwable)
            }
        }
    }

    /**
     * Detect if password ends or starts with spaces.
     */
    private fun spaceInPassword() = views.passwordField.text.toString().let { it.trim() != it }
}
