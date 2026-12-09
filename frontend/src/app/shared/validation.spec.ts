import { FormControl, FormGroup, Validators } from '@angular/forms';
import { dateRange, matchingPasswords, nonblank, passwordBytes } from './validation';
import { safeReturn } from '../core/auth/auth';
describe('Form boundaries', () => {
  it('rejects whitespace and accepts meaningful text', () => {
    const control = new FormControl('  ', nonblank);
    expect(control.valid).toBe(false);
    control.setValue(' a ');
    expect(control.valid).toBe(true);
  });
  it('measures passwords in UTF-8 bytes', () => {
    const control = new FormControl('🔒'.repeat(18), [Validators.minLength(8), passwordBytes]);
    expect(control.valid).toBe(true);
    control.setValue('🔒'.repeat(19));
    expect(control.hasError('passwordBytes')).toBe(true);
  });
  it('requires password confirmation', () => {
    const form = new FormGroup(
      { password: new FormControl('abcdefgh'), confirmPassword: new FormControl('abcdefgi') },
      matchingPasswords,
    );
    expect(form.invalid).toBe(true);
    form.controls.confirmPassword.setValue('abcdefgh');
    expect(form.valid).toBe(true);
  });
  it('compares dates as calendar dates including DST boundaries', () => {
    const form = new FormGroup(
      { dueDateFrom: new FormControl('2026-03-29'), dueDateTo: new FormControl('2026-03-28') },
      dateRange,
    );
    expect(form.invalid).toBe(true);
    form.controls.dueDateTo.setValue('2026-03-29');
    expect(form.valid).toBe(true);
  });
  it('restricts return routes to the application', () => {
    for (const path of ['//evil.example', '/login', 'https://evil.example', '/projects\\evil'])
      expect(safeReturn(path)).toBe('/projects');
    expect(safeReturn('/projects/12/tasks?search=test')).toBe('/projects/12/tasks?search=test');
  });
});
