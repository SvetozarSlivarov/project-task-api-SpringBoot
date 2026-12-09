import { AbstractControl, ValidatorFn } from '@angular/forms';
export const nonblank: ValidatorFn = (control) =>
  typeof control.value === 'string' && control.value.trim() ? null : { nonblank: true };
export const passwordBytes: ValidatorFn = (control) =>
  new TextEncoder().encode(control.value || '').length <= 72 ? null : { passwordBytes: true };
export const matchingPasswords: ValidatorFn = (control) =>
  control.get('password')?.value === control.get('confirmPassword')?.value
    ? null
    : { mismatch: true };
export const dateRange: ValidatorFn = (control) => {
  const from = control.get('dueDateFrom')?.value;
  const to = control.get('dueDateTo')?.value;
  return from && to && from > to ? { dateRange: true } : null;
};
export function fieldMessage(control: AbstractControl): string {
  const errors = control.errors || {};
  if (errors['server']) return errors['server'];
  if (errors['required'] || errors['nonblank']) return 'This field is required.';
  if (errors['email']) return 'Enter a valid email address.';
  if (errors['minlength'])
    return 'Use at least ' + errors['minlength'].requiredLength + ' characters.';
  if (errors['maxlength'])
    return 'Use at most ' + errors['maxlength'].requiredLength + ' characters.';
  if (errors['passwordBytes'])
    return 'Password must be at most 72 UTF-8 bytes. Some characters use more than one byte.';
  return 'Check this value.';
}
