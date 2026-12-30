import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import type { Credentials } from './api';

// Mirrors the backend DTO limits (email <= 180, password <= 200). No password policy here: that is
// a registration concern, and enforcing it at login would lock out legitimate accounts.
const credentialsSchema = z.object({
  email: z
    .string()
    .trim()
    .min(1, 'Ingresá tu correo electrónico.')
    .max(180, 'El correo es demasiado largo.')
    .pipe(z.email('Ingresá un correo electrónico válido.')),
  password: z.string().min(1, 'Ingresá tu contraseña.').max(200, 'La contraseña es demasiado larga.'),
});

interface CredentialsFormProps {
  submitLabel: string;
  pendingLabel: string;
  pending: boolean;
  errorMessage?: string | null;
  onSubmit: (credentials: Credentials) => void;
  /** The form refused the attempt before sending it: whatever the server said about an earlier one no longer applies. */
  onInvalid: () => void;
}

export function CredentialsForm({
  submitLabel,
  pendingLabel,
  pending,
  errorMessage,
  onSubmit,
  onInvalid,
}: CredentialsFormProps) {
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<Credentials>({ resolver: zodResolver(credentialsSchema), mode: 'onSubmit' });

  return (
    <form noValidate onSubmit={(event) => void handleSubmit(onSubmit, onInvalid)(event)} className="space-y-5">
      {errorMessage ? <Alert tone="error">{errorMessage}</Alert> : null}
      <Field
        label="Correo electrónico"
        type="email"
        inputMode="email"
        autoComplete="username"
        autoCapitalize="none"
        placeholder="nombre@correo.com"
        spellCheck={false}
        required
        error={errors.email?.message}
        {...register('email')}
      />
      <Field
        label="Contraseña"
        type="password"
        autoComplete="current-password"
        required
        revealable
        error={errors.password?.message}
        {...register('password')}
      />
      <Button type="submit" block loading={pending} className="min-h-12">
        {pending ? pendingLabel : submitLabel}
      </Button>
    </form>
  );
}
