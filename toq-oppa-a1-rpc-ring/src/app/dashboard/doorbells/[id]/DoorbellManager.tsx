'use client';

import { useRouter } from 'next/navigation';
import { useState } from 'react';
import {
  deleteDoorbellWithPhoto,
  removeFacadePhotoConfirmed,
  removePhotoOnly,
  type DoorbellDeleteClient,
} from '@/lib/doorbells/delete';
import { removeMember, type DoorbellMember, type MemberDeleteClient } from '@/lib/doorbells/members';
import {
  buildFacadePath,
  FACADE_BUCKET,
  validatePhotoFile,
} from '@/lib/doorbells/photo';
import { doorbellFormSchema, type Doorbell } from '@/lib/doorbells/validation';
import { supabaseBrowser } from '@/lib/supabase/client';
import DoorbellForm, { formStateFromDoorbell, type DoorbellFormState } from '../DoorbellForm';

export default function DoorbellManager({
  doorbell,
  members,
  currentUserId,
  photoUrl,
}: {
  doorbell: Doorbell;
  members: DoorbellMember[];
  currentUserId: string;
  photoUrl: string | null;
}) {
  const router = useRouter();
  const [state, setState] = useState<DoorbellFormState>(formStateFromDoorbell(doorbell));
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const myRole = members.find((m) => m.user_id === currentUserId)?.role;
  const isOwner = myRole === 'owner';

  function report(ok: string) {
    setMessage(ok);
    setError(null);
    router.refresh();
  }
  function fail(text: string) {
    setError(text);
    setMessage(null);
  }

  async function save(event: React.FormEvent) {
    event.preventDefault();
    const parsed = doorbellFormSchema.safeParse({
      title: state.title,
      address_line: state.address_line,
      reference_note: state.reference_note,
      quick_instruction: state.quick_instruction,
      status: state.status,
      lat: state.lat,
      lng: state.lng,
      geofence_radius_m: state.geofence_radius_m,
      geofence_mode: state.geofence_mode,
    });
    if (!parsed.success) {
      fail(parsed.error.issues[0]?.message ?? 'Verifique os dados.');
      return;
    }
    setBusy(true);
    try {
      // Sem .select(): contagem exata confirma a linha afetada (RLS).
      const { error: err, count } = await supabaseBrowser()
        .from('doorbells')
        .update(parsed.data, { count: 'exact' })
        .eq('id', doorbell.id);
      if (err || !count) {
        fail('Não foi possível salvar. Somente proprietários podem editar a campainha.');
        return;
      }
      report('Campainha atualizada.');
    } finally {
      setBusy(false);
    }
  }

  async function remove(targetId: string) {
    setBusy(true);
    try {
      const result = await removeMember(
        supabaseBrowser() as unknown as MemberDeleteClient,
        { members, actorId: currentUserId, doorbellId: doorbell.id, targetId },
      );
      if (result.status === 'removed') {
        if (targetId === currentUserId) {
          router.push('/dashboard');
          router.refresh();
        } else {
          report('Membro removido.');
        }
      } else {
        fail(result.message);
      }
    } finally {
      setBusy(false);
    }
  }

  async function uploadPhoto(event: React.ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    const validation = validatePhotoFile(file);
    if (!validation.ok) {
      fail(validation.message);
      return;
    }
    setBusy(true);
    try {
      const supabase = supabaseBrowser();
      const path = buildFacadePath(doorbell.id, validation.extension, Date.now());
      const { error: upErr } = await supabase.storage
        .from(FACADE_BUCKET)
        .upload(path, file, { contentType: file.type, upsert: false });
      if (upErr) {
        fail('Não foi possível enviar a foto. Somente proprietários podem alterar a foto.');
        return;
      }
      const { error: updErr, count } = await supabase
        .from('doorbells')
        .update({ facade_photo_path: path }, { count: 'exact' })
        .eq('id', doorbell.id);
      if (updErr || !count) {
        const cleanup = await removeFacadePhotoConfirmed(
          supabase as unknown as DoorbellDeleteClient,
          { doorbellId: doorbell.id, path },
        );
        fail(
          cleanup.status === 'removed'
            ? 'A foto foi enviada, mas não foi possível vinculá-la à campainha. ' +
              'O arquivo enviado foi removido.'
            : 'A foto foi enviada, mas não foi possível vinculá-la à campainha nem ' +
              'confirmar a remoção do arquivo enviado. Tente novamente.',
        );
        return;
      }
      if (doorbell.facade_photo_path && doorbell.facade_photo_path !== path) {
        const old = await removeFacadePhotoConfirmed(
          supabase as unknown as DoorbellDeleteClient,
          { doorbellId: doorbell.id, path: doorbell.facade_photo_path },
        );
        if (old.status === 'failed') {
          fail(
            'Foto da fachada atualizada, mas a foto anterior não foi removida do ' +
              'armazenamento. Tente substituí-la novamente.',
          );
          router.refresh();
          return;
        }
      }
      report('Foto da fachada atualizada.');
    } finally {
      setBusy(false);
    }
  }

  async function removePhoto() {
    if (!doorbell.facade_photo_path) return;
    setBusy(true);
    try {
      const result = await removePhotoOnly(
        supabaseBrowser() as unknown as DoorbellDeleteClient,
        { doorbellId: doorbell.id, path: doorbell.facade_photo_path, isOwner },
      );
      if (result.status === 'removed') {
        report('Foto da fachada removida.');
      } else {
        fail(result.message);
        router.refresh();
      }
    } finally {
      setBusy(false);
    }
  }

  async function deleteDoorbell() {
    if (!window.confirm('Excluir esta campainha definitivamente?')) return;
    setBusy(true);
    try {
      // A foto é removida do Storage antes da campainha (Correção A):
      // excluir a campainha primeiro revogaria a autorização de Storage.
      const result = await deleteDoorbellWithPhoto(
        supabaseBrowser() as unknown as DoorbellDeleteClient,
        { doorbellId: doorbell.id, photoPath: doorbell.facade_photo_path, isOwner },
      );
      if (result.status === 'deleted') {
        router.push('/dashboard');
        router.refresh();
      } else {
        fail(result.message);
        router.refresh();
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      {message ? (
        <p className="success" role="status">
          {message}
        </p>
      ) : null}
      {error ? (
        <p className="error" role="alert">
          {error}
        </p>
      ) : null}

      <section className="card">
        <h2>Dados da campainha</h2>
        {isOwner ? (
          <form onSubmit={save}>
            <DoorbellForm state={state} onChange={setState} submitLabel="Salvar alterações" busy={busy} />
          </form>
        ) : (
          <p>
            Você é membro desta campainha. Somente proprietários podem editar os dados.
          </p>
        )}
      </section>

      <section className="card">
        <h2>Foto da fachada</h2>
        {photoUrl ? (
          // URL assinada de curta duração gerada no servidor.
          // eslint-disable-next-line @next/next/no-img-element
          <img className="facade" src={photoUrl} alt={`Fachada de ${doorbell.title}`} />
        ) : (
          <p>Nenhuma foto cadastrada.</p>
        )}
        {isOwner ? (
          <>
            <label htmlFor="facade-photo">Enviar ou substituir foto (JPEG, PNG ou WebP, até 5 MB)</label>
            <input id="facade-photo" type="file" accept="image/jpeg,image/png,image/webp"
              onChange={uploadPhoto} disabled={busy} />
            {doorbell.facade_photo_path ? (
              <p>
                <button type="button" className="danger small" onClick={removePhoto} disabled={busy}>
                  Remover foto
                </button>
              </p>
            ) : null}
          </>
        ) : (
          <p className="hint">Somente proprietários podem alterar a foto.</p>
        )}
      </section>

      <section className="card">
        <h2>Proprietários e membros</h2>
        <p className="hint">
          Uma campainha pode ter vários proprietários. O último proprietário não pode ser
          removido nem sair. Alterar o papel de um membro ainda não é possível nesta etapa,
          e o convite de novos membros aguarda decisão do projeto.
        </p>
        <table>
          <thead>
            <tr>
              <th scope="col">Pessoa</th>
              <th scope="col">Papel</th>
              <th scope="col">Ação</th>
            </tr>
          </thead>
          <tbody>
            {members.map((m) => (
              <tr key={m.user_id}>
                <td>
                  {m.user_id === currentUserId ? 'Você' : `Membro ${m.user_id.slice(0, 8)}…`}
                </td>
                <td>{m.role === 'owner' ? 'Proprietário' : 'Membro'}</td>
                <td>
                  {isOwner || m.user_id === currentUserId ? (
                    <button
                      type="button"
                      className="danger small"
                      disabled={busy}
                      onClick={() => remove(m.user_id)}
                    >
                      {m.user_id === currentUserId ? 'Sair da campainha' : 'Remover'}
                    </button>
                  ) : null}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>

      {isOwner ? (
        <section className="card">
          <h2>Excluir campainha</h2>
          <p>Esta ação apaga a campainha e seus membros. Não pode ser desfeita.</p>
          <button type="button" className="danger" onClick={deleteDoorbell} disabled={busy}>
            Excluir campainha
          </button>
        </section>
      ) : null}
    </>
  );
}
