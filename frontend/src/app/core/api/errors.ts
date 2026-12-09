import { HttpErrorResponse } from '@angular/common/http';
import { FormGroup } from '@angular/forms';
export function errorMessage(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) return 'Something went wrong. Please try again.';
  if (error.status === 0)
    return 'The service could not be reached. Your input is saved on this page. Check the latest data before submitting again.';
  if (error.status === 412)
    return 'Someone changed this item. Review the latest values before saving your draft.';
  if (error.status === 428) return 'This item needs to be reloaded before you can change it.';
  if (error.status === 403)
    return 'You no longer have permission for this action. Reload to check your access.';
  if (error.status === 404) return 'This item is unavailable or you no longer have access.';
  if (error.status >= 500)
    return 'The service is temporarily unavailable. Your input is saved on this page.';
  return error.error?.message || 'The request could not be completed. Please try again.';
}
export function formError(error: unknown, form: FormGroup): string {
  if (error instanceof HttpErrorResponse && error.error?.fieldErrors) {
    for (const [field, message] of Object.entries(error.error.fieldErrors)) {
      const control = form.get(field);
      if (control) {
        control.setErrors({ server: String(message) });
        control.markAsTouched();
      }
    }
  }
  return errorMessage(error);
}
export const changed = (error: unknown) =>
  error instanceof HttpErrorResponse && [412, 428].includes(error.status);
