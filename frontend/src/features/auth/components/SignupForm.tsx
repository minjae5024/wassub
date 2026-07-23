"use client";

import { useRouter } from "next/navigation";
import { useState, type SubmitEvent as ReactSubmitEvent } from "react";
import { ApiRequestError, type ApiFieldError } from "@/lib/api/http-client";
import { signup } from "../api/auth-api";
import { authTokenStore } from "../storage/auth-token-store";
import { AuthField, submitButtonClassName } from "./AuthShell";

type FieldName = "name" | "email" | "password" | "password-confirm" | "terms";
type Errors = Partial<Record<FieldName, string>>;

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PASSWORD_PATTERN = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).{8,}$/;
const FIELD_NAMES: FieldName[] = [
  "name",
  "email",
  "password",
  "password-confirm",
  "terms",
];

function validateField(name: FieldName, form: HTMLFormElement): string | undefined {
  const data = new FormData(form);
  const value = String(data.get(name) ?? "").trim();

  switch (name) {
    case "name":
      return value.length > 0 && value.length <= 50
        ? undefined
        : "이름을 1자 이상 50자 이하로 입력해 주세요.";
    case "email":
      return EMAIL_PATTERN.test(value) && value.length <= 255
        ? undefined
        : "올바른 이메일 주소를 255자 이하로 입력해 주세요.";
    case "password":
      return PASSWORD_PATTERN.test(value)
        ? undefined
        : "영문 대문자, 소문자와 숫자를 포함해 8자 이상 입력해 주세요.";
    case "password-confirm":
      return value && value === String(data.get("password") ?? "")
        ? undefined
        : "비밀번호가 일치하지 않습니다.";
    case "terms":
      return data.get("terms") ? undefined : "약관에 동의해 주세요.";
  }
}

function getFieldErrors(apiErrors: ApiFieldError[] = []): Errors {
  const backendToFormField: Record<string, FieldName | undefined> = {
    name: "name",
    email: "email",
    password: "password",
    passwordConfirm: "password-confirm",
    terms: "terms",
    passwordConfirmed: "password-confirm",
  };

  return Object.fromEntries(
    apiErrors.flatMap(({ field, reason }) => {
      const formField = backendToFormField[field];
      return formField ? [[formField, reason]] : [];
    }),
  ) as Errors;
}

function focusFirstError(form: HTMLFormElement, errors: Errors) {
  const firstInvalidField = FIELD_NAMES.find((name) => errors[name]);
  const invalidElement = form.elements.namedItem(firstInvalidField ?? "name");

  if (invalidElement instanceof HTMLElement) {
    invalidElement.focus();
  }
}

export function SignupForm() {
  const router = useRouter();
  const [errors, setErrors] = useState<Errors>({});
  const [formError, setFormError] = useState<string>();
  const [isSubmitting, setIsSubmitting] = useState(false);

  const validate = (name: FieldName, form: HTMLFormElement) => {
    setErrors((current) => ({ ...current, [name]: validateField(name, form) }));
  };

  const handleSubmit = async (event: ReactSubmitEvent<HTMLFormElement>) => {
    event.preventDefault();
    setFormError(undefined);

    const nextErrors = Object.fromEntries(
      FIELD_NAMES.flatMap((name) => {
        const error = validateField(name, event.currentTarget);
        return error ? [[name, error]] : [];
      }),
    ) as Errors;

    setErrors(nextErrors);

    if (Object.keys(nextErrors).length > 0) {
      focusFirstError(event.currentTarget, nextErrors);
      return;
    }

    const form = event.currentTarget;
    const data = new FormData(form);
    setIsSubmitting(true);

    try {
      const tokens = await signup({
        name: String(data.get("name") ?? "").trim(),
        email: String(data.get("email") ?? "").trim(),
        password: String(data.get("password") ?? ""),
        passwordConfirm: String(data.get("password-confirm") ?? ""),
        terms: data.get("terms") !== null,
      });
      authTokenStore.save(tokens, "session");
      router.replace("/dashboard");
    } catch (requestError) {
      if (requestError instanceof ApiRequestError) {
        const apiFieldErrors = getFieldErrors(requestError.details?.errors);
        setErrors(apiFieldErrors);
        setFormError(requestError.message);

        if (Object.keys(apiFieldErrors).length > 0) {
          focusFirstError(form, apiFieldErrors);
        }
      } else {
        setFormError("회원가입 중 오류가 발생했습니다.");
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <form className="space-y-4" noValidate onSubmit={handleSubmit}>
      <fieldset disabled={isSubmitting} className="contents">
        <AuthField
          id="name"
          label="이름"
          placeholder="홍길동"
          autoComplete="name"
          maxLength={50}
          error={errors.name}
          onBlur={(event) => validate("name", event.currentTarget.form!)}
          onChange={() =>
            errors.name &&
            setErrors((current) => ({ ...current, name: undefined }))
          }
        />
        <AuthField
          id="email"
          label="이메일"
          type="email"
          placeholder="name@example.com"
          autoComplete="email"
          maxLength={255}
          error={errors.email}
          onBlur={(event) => validate("email", event.currentTarget.form!)}
          onChange={() =>
            errors.email &&
            setErrors((current) => ({ ...current, email: undefined }))
          }
        />
        <AuthField
          id="password"
          label="비밀번호"
          type="password"
          placeholder="비밀번호를 입력하세요"
          autoComplete="new-password"
          hint="영문 대문자, 소문자와 숫자를 포함해 8자 이상 입력해 주세요."
          minLength={8}
          pattern="(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,}"
          error={errors.password}
          onBlur={(event) => validate("password", event.currentTarget.form!)}
          onChange={() =>
            errors.password &&
            setErrors((current) => ({ ...current, password: undefined }))
          }
        />
        <AuthField
          id="password-confirm"
          label="비밀번호 확인"
          type="password"
          placeholder="비밀번호를 다시 입력하세요"
          autoComplete="new-password"
          error={errors["password-confirm"]}
          onBlur={(event) =>
            validate("password-confirm", event.currentTarget.form!)
          }
          onChange={() =>
            errors["password-confirm"] &&
            setErrors((current) => ({
              ...current,
              "password-confirm": undefined,
            }))
          }
        />
        <div>
          <label className="flex cursor-pointer items-start gap-2 pt-1 font-sans text-sm leading-5 text-content-muted">
            <input
              type="checkbox"
              name="terms"
              required
              aria-invalid={errors.terms ? true : undefined}
              aria-describedby={errors.terms ? "terms-error" : undefined}
              onChange={(event) => validate("terms", event.currentTarget.form!)}
              className="mt-0.5 size-4 shrink-0 accent-accent-bright"
            />
            <span>
              서비스 이용약관과 개인정보 처리방침에 동의합니다.{" "}
              <span aria-hidden="true" className="font-bold text-accent">
                *
              </span>
            </span>
          </label>
          {errors.terms ? (
            <p
              id="terms-error"
              role="alert"
              className="mt-2 font-sans text-xs font-bold text-danger-content"
            >
              {errors.terms}
            </p>
          ) : null}
        </div>
      </fieldset>

      {formError ? (
        <p role="alert" className="font-sans text-sm font-bold text-danger-content">
          {formError}
        </p>
      ) : null}

      <button
        type="submit"
        disabled={isSubmitting}
        aria-busy={isSubmitting}
        className={`${submitButtonClassName} disabled:cursor-wait disabled:opacity-60`}
      >
        {isSubmitting ? "계정 생성 중..." : "계정 만들기 →"}
      </button>
    </form>
  );
}
