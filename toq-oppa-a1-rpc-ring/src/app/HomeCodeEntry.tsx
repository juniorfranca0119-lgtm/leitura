'use client';

import { useState } from 'react';
import { useRouter } from 'next/navigation';
import { buildVisitorPath, type HomeVisitorRole } from '@/lib/home-options';

export default function HomeCodeEntry({
  role,
  label,
}: {
  role: HomeVisitorRole;
  label: string;
}) {
  const router = useRouter();
  const [code, setCode] = useState('');
  const [error, setError] = useState('');

  function onSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const path = buildVisitorPath(role, code);
    if (!path) {
      setError('Digite o código de 8 caracteres da campainha.');
      return;
    }
    router.push(path);
  }

  const inputId = `codigo-${role}`;
  return (
    <form onSubmit={onSubmit} noValidate>
      <label htmlFor={inputId}>Código da campainha</label>
      <input
        id={inputId}
        name="code"
        value={code}
        onChange={(event) => {
          setCode(event.target.value);
          setError('');
        }}
        placeholder="Ex.: ab3def7h"
        autoComplete="off"
        autoCapitalize="none"
        spellCheck={false}
        maxLength={12}
      />
      {error ? (
        <p className="error" role="alert">
          {error}
        </p>
      ) : null}
      <button type="submit">{label}</button>
    </form>
  );
}
