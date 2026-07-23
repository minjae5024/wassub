"use client";

import { useState, type FormEvent } from "react";
import { AuthField, submitButtonClassName } from "./AuthShell";

type FieldName = "name" | "email" | "password" | "password-confirm" | "terms";
type Errors = Partial<Record<FieldName, string>>;

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d).{8,}$/;

function validateField(name: FieldName, form: HTMLFormElement): string | undefined {
  const data = new FormData(form);
  const value = String(data.get(name) ?? "").trim();

  switch (name) {
    case "name":
      return value.length >= 2 ? undefined : "이름을 2자 이상 입력해 주세요.";
    case "email":
      return EMAIL_PATTERN.test(value) ? undefined : "올바른 이메일 주소를 입력해 주세요.";
    case "password":
      return PASSWORD_PATTERN.test(value)
        ? undefined
        : "영문과 숫자를 포함해 8자 이상 입력해 주세요.";
    case "password-confirm":
      return value && value === String(data.get("password") ?? "")
        ? undefined
        : "비밀번호가 일치하지 않습니다.";
    case "terms":
      return data.get("terms") ? undefined : "약관에 동의해 주세요.";
  }
}

export function SignupForm() {
  const [errors, setErrors] = useState<Errors>({});

  const validate = (name: FieldName, form: HTMLFormElement) => {
    setErrors((current) => ({ ...current, [name]: validateField(name, form) }));
  };

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();

    const names: FieldName[] = ["name", "email", "password", "password-confirm", "terms"];
    const nextErrors = Object.fromEntries(
      names.flatMap((name) => {
        const error = validateField(name, event.currentTarget);
        return error ? [[name, error]] : [];
      }),
    ) as Errors;

    setErrors(nextErrors);

    if (Object.keys(nextErrors).length > 0) {
      const firstInvalidField = names.find((name) => nextErrors[name]);
      const invalidElement = event.currentTarget.elements.namedItem(
        firstInvalidField ?? "name",
      );

      if (invalidElement instanceof HTMLElement) {
        invalidElement.focus();
      }
    }
  };

  return (
    <form className="space-y-4" noValidate onSubmit={handleSubmit}>
      <AuthField
        id="name"
        label="이름"
        placeholder="홍길동"
        autoComplete="name"
        minLength={2}
        error={errors.name}
        onBlur={(event) => validate("name", event.currentTarget.form!)}
        onChange={() => errors.name && setErrors((current) => ({ ...current, name: undefined }))}
      />
      <AuthField
        id="email"
        label="이메일"
        type="email"
        placeholder="name@example.com"
        autoComplete="email"
        error={errors.email}
        onBlur={(event) => validate("email", event.currentTarget.form!)}
        onChange={() => errors.email && setErrors((current) => ({ ...current, email: undefined }))}
      />
      <AuthField
        id="password"
        label="비밀번호"
        type="password"
        placeholder="비밀번호를 입력하세요"
        autoComplete="new-password"
        hint="영문, 숫자를 포함해 8자 이상 입력해 주세요."
        minLength={8}
        pattern="(?=.*[A-Za-z])(?=.*\\d).{8,}"
        error={errors.password}
        onBlur={(event) => validate("password", event.currentTarget.form!)}
        onChange={() => errors.password && setErrors((current) => ({ ...current, password: undefined }))}
      />
      <AuthField
        id="password-confirm"
        label="비밀번호 확인"
        type="password"
        placeholder="비밀번호를 다시 입력하세요"
        autoComplete="new-password"
        error={errors["password-confirm"]}
        onBlur={(event) => validate("password-confirm", event.currentTarget.form!)}
        onChange={() =>
          errors["password-confirm"] &&
          setErrors((current) => ({ ...current, "password-confirm": undefined }))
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
            <span aria-hidden="true" className="font-bold text-accent">*</span>
          </span>
        </label>
        {errors.terms ? (
          <p id="terms-error" role="alert" className="mt-2 font-sans text-xs font-bold text-red-700">
            {errors.terms}
          </p>
        ) : null}
      </div>
      <button type="submit" className={submitButtonClassName}>
        계정 만들기 →
      </button>
    </form>
  );
}
