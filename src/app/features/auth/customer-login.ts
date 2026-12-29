import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { finalize } from 'rxjs';
import { AuthSessionService } from '../../core/auth/auth-session.service';
import { TurnstileWidget, type TurnstileState } from '../../core/turnstile/turnstile-widget';

@Component({
  selector: 'app-customer-login',
  imports: [ReactiveFormsModule, RouterLink, TranslocoPipe, TurnstileWidget],
  templateUrl: './customer-login.html',
  styleUrl: './customer-login.scss',
})
export class CustomerLogin {
  protected readonly session = inject(AuthSessionService);
  protected readonly transloco = inject(TranslocoService);

  private readonly formBuilder = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly router = inject(Router);
  private readonly turnstile = viewChild(TurnstileWidget);

  protected readonly isLoadingSession = signal(true);
  protected readonly isSubmitting = signal(false);
  protected readonly errorKey = signal<string | null>(null);

  private readonly verificationEmail = signal<string | null>(null);

  protected readonly verificationRequired = computed(() => this.verificationEmail() !== null);
  protected readonly turnstileState = signal<TurnstileState>({
    ready: false,
    token: null,
  });

  protected readonly loginForm = this.formBuilder.nonNullable.group({
    email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]],
    password: ['', Validators.required],
  });

  constructor() {
    this.loginForm.controls.email.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((email) => {
        const verificationEmail = this.verificationEmail();

        if (verificationEmail !== null && this.normalizeEmail(email) !== verificationEmail) {
          this.clearVerification();
          this.errorKey.set(null);
          this.loginForm.controls.password.reset();
        }
      });

    this.session
      .refresh()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.isLoadingSession.set(false)),
      )
      .subscribe({
        error: () => {
          this.errorKey.set('customerLogin.errors.sessionUnavailable');
        },
        next: () => this.redirectToMfaIfRequired(),
      });
  }

  protected submit(): void {
    if (this.isLoadingSession() || this.isSubmitting() || this.session.isAuthenticated()) {
      return;
    }

    if (this.verificationRequired() && !this.turnstileState().ready) {
      return;
    }

    this.errorKey.set(null);
    this.loginForm.markAllAsTouched();

    if (this.loginForm.invalid) {
      return;
    }

    const credentials = this.loginForm.getRawValue();
    const turnstileToken = this.verificationRequired() ? this.turnstileState().token : null;

    this.isSubmitting.set(true);
    this.loginForm.disable({ emitEvent: false });

    this.session
      .login(credentials, turnstileToken)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          this.isSubmitting.set(false);
          this.loginForm.enable({ emitEvent: false });
        }),
      )
      .subscribe({
        next: () => {
          this.clearVerification();
          this.loginForm.controls.password.reset();
          this.redirectToMfaIfRequired();
        },
        error: (error: unknown) => {
          this.errorKey.set(this.loginError(error));

          if (this.isVerificationRequired(error)) {
            this.verificationEmail.set(this.normalizeEmail(credentials.email));
          } else {
            this.loginForm.controls.password.reset();
          }

          // A verification token can only be used once.
          this.turnstile()?.reset();
        },
      });
  }

  private normalizeEmail(email: string): string {
    return email.trim().toLowerCase();
  }

  private clearVerification(): void {
    this.verificationEmail.set(null);
    this.turnstileState.set({
      ready: false,
      token: null,
    });
  }

  private isVerificationRequired(error: unknown): boolean {
    return (
      error instanceof HttpErrorResponse && error.error?.code === 'LOGIN_VERIFICATION_REQUIRED'
    );
  }

  private loginError(error: unknown): string {
    if (this.isVerificationRequired(error)) return 'customerLogin.errors.verificationRequired';

    if (error instanceof HttpErrorResponse) {
      if (error.error?.code === 'TURNSTILE_REJECTED') return 'turnstile.rejected';
      if (error.error?.code === 'TURNSTILE_UNAVAILABLE') return 'turnstile.unavailable';
      if (error.status === 429) return 'customerLogin.errors.tooManyAttempts';
      if (error.status === 401) return 'customerLogin.errors.invalidCredentials';
    }
    return 'customerLogin.errors.loginUnavailable';
  }

  protected logout(): void {
    if (this.isLoadingSession() || this.isSubmitting()) {
      return;
    }

    this.errorKey.set(null);
    this.isSubmitting.set(true);

    this.session
      .logout()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.isSubmitting.set(false)),
      )
      .subscribe({
        next: () => {
          this.loginForm.reset();
        },
        error: () => {
          this.errorKey.set('customerLogin.errors.logoutUnavailable');
        },
      });
  }

  private redirectToMfaIfRequired(): void {
    if (this.session.mfaRequired()) {
      const language = this.transloco.getActiveLang() === 'en' ? 'en' : 'pl';

      void this.router.navigate(['/', language, 'account', 'mfa']);
    }
  }
}
