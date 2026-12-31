package com.sonora.music.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.sonora.music.BuildConfig;
import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.repository.AuthRepository;
import com.sonora.music.databinding.ActivityLoginBinding;
import com.sonora.music.ui.main.MainActivity;
import com.sonora.music.ui.onboarding.OnboardingActivity;
import com.sonora.music.util.Constants;

/**
 * Google-only authentication using Firebase Authentication.
 * Exchanges the verified Firebase ID token with FastAPI POST /api/v1/auth/firebase.
 */
public class LoginActivity extends AppCompatActivity {
    private ActivityLoginBinding binding;
    private AuthRepository authRepository;
    private GoogleSignInClient googleSignInClient;

    private final ActivityResultLauncher<Intent> signInLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getData() == null) {
                    setLoading(false);
                    showError(getString(R.string.login_cancelled));
                    return;
                }
                Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(result.getData());
                try {
                    GoogleSignInAccount account = task.getResult(ApiException.class);
                    if (account == null || account.getIdToken() == null) {
                        setLoading(false);
                        showError("Google Sign-In did not return an ID token.");
                        return;
                    }
                    signInToFirebaseWithGoogle(account.getIdToken());
                } catch (ApiException e) {
                    setLoading(false);
                    if (e.getStatusCode() == 12501) {
                        showError(getString(R.string.login_cancelled));
                    } else if (e.getStatusCode() == 10) {
                        showError(getString(R.string.firebase_sha1_mismatch));
                    } else {
                        showError("Google Sign-In failed (code " + e.getStatusCode() + ").");
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        authRepository = SonoraApp.get().getAuthRepository();

        String webClientId = authRepository.getDefaultWebClientId();
        if (authRepository.isFirebaseInitialized() && webClientId != null) {
            GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(webClientId)
                    .requestEmail()
                    .build();
            googleSignInClient = GoogleSignIn.getClient(this, gso);
        } else {
            showFirebaseConfigError();
        }

        binding.btnGoogleSignIn.setOnClickListener(v -> startGoogleSignIn());
        binding.btnGuestBrowse.setOnClickListener(v -> {
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra(Constants.EXTRA_GUEST_MODE, true);
            startActivity(intent);
            finish();
        });
    }

    private void showFirebaseConfigError() {
        if (!BuildConfig.HAS_GOOGLE_SERVICES_FILE || !authRepository.isFirebaseInitialized()) {
            showError(getString(R.string.firebase_not_configured_client));
        } else {
            showError(getString(R.string.firebase_missing_web_client_id));
        }
    }

    private void startGoogleSignIn() {
        hideError();
        if (!authRepository.isFirebaseInitialized() || googleSignInClient == null) {
            showFirebaseConfigError();
            return;
        }
        setLoading(true);
        googleSignInClient.signOut().addOnCompleteListener(task ->
                signInLauncher.launch(googleSignInClient.getSignInIntent())
        );
    }

    private void signInToFirebaseWithGoogle(String googleIdToken) {
        AuthCredential credential = GoogleAuthProvider.getCredential(googleIdToken, null);
        FirebaseAuth.getInstance().signInWithCredential(credential)
                .addOnSuccessListener(authResult -> {
                    FirebaseUser user = authResult.getUser();
                    if (user == null) {
                        setLoading(false);
                        showError("Firebase authentication returned no user.");
                        return;
                    }
                    user.getIdToken(true).addOnSuccessListener(tokenResult -> {
                        String idToken = tokenResult.getToken();
                        if (idToken == null || idToken.isEmpty()) {
                            setLoading(false);
                            showError("Failed to retrieve Firebase ID token.");
                            return;
                        }
                        exchangeWithBackend(idToken);
                    }).addOnFailureListener(e -> {
                        setLoading(false);
                        showError("Failed to fetch ID token: " + e.getMessage());
                    });
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    showError("Firebase authentication failed: " + e.getMessage());
                });
    }

    private void exchangeWithBackend(String idToken) {
        authRepository.exchangeFirebaseIdToken(idToken, result -> runOnUiThread(() -> {
            setLoading(false);
            if (result.isSuccess && result.data != null) {
                SonoraApp.get().getLibraryRepository().syncFavoriteIndex();
                if (result.data.onboardingRequired) {
                    startActivity(new Intent(this, OnboardingActivity.class));
                } else {
                    startActivity(new Intent(this, MainActivity.class));
                }
                finish();
            } else {
                showError(result.errorMessage != null ? result.errorMessage : "Backend authentication failed.");
            }
        }));
    }

    private void setLoading(boolean loading) {
        binding.loadingOverlay.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnGoogleSignIn.setEnabled(!loading);
        binding.btnGuestBrowse.setEnabled(!loading);
    }

    private void showError(String msg) {
        binding.tvErrorBanner.setText(msg);
        binding.tvErrorBanner.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        binding.tvErrorBanner.setVisibility(View.GONE);
    }
}
