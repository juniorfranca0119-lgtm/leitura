'use client';

import { useRouter } from 'next/navigation';
import { useState } from 'react';
import { supabaseBrowser } from '@/lib/supabase/client';

export default function LogoutButton() {
  const router = useRouter();
  const [busy, setBusy] = useState(false);

  async function logout() {
    setBusy(true);
    try {
      await supabaseBrowser().auth.signOut();
    } finally {
      router.push('/login');
      router.refresh();
    }
  }

  return (
    <button type="button" className="secondary small" onClick={logout} disabled={busy}>
      {busy ? 'Saindo…' : 'Sair'}
    </button>
  );
}
