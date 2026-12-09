import { provideHttpClient, withNoXsrfProtection } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { ProjectEditor } from './project-editor';
import { Workspace } from './workspace';
import { Project } from '../../core/api/models';
const project: Project = {
  id: 1,
  version: 0,
  name: 'Original',
  description: '',
  ownerId: 1,
  ownerDisplayName: 'Alice',
  memberCount: 1,
  createdAt: '',
  updatedAt: '',
};
describe('Project editor conflicts', () => {
  it('preserves the draft and only uses the new version after explicit review', async () => {
    const context = { project: signal<Project | null>(project), id: 1 };
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withNoXsrfProtection()),
        provideHttpClientTesting(),
        { provide: Workspace, useValue: context },
      ],
    });
    const fixture = TestBed.createComponent(ProjectEditor);
    const component = fixture.componentInstance;
    const http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    component.form.patchValue({ name: 'My draft' });
    const save = component.save();
    const first = http.expectOne('/api/projects/1');
    expect(first.request.headers.get('If-Match')).toBe('"0"');
    first.flush({}, { status: 412, statusText: 'Changed' });
    await Promise.resolve();
    await Promise.resolve();
    http.expectOne('/api/projects/1').flush({ ...project, name: 'Other update', version: 1 });
    await save;
    expect(component.form.getRawValue().name).toBe('My draft');
    expect(component.original()?.version).toBe(0);
    expect(component.latest()?.name).toBe('Other update');
    await component.save();
    http.expectNone('/api/projects/1');
    component.resolve(false);
    const next = component.save();
    const second = http.expectOne('/api/projects/1');
    expect(second.request.headers.get('If-Match')).toBe('"1"');
    expect(second.request.body.name).toBe('My draft');
    second.flush({ ...project, name: 'My draft', version: 2 });
    await next;
    http.verify();
  });
});
