import {
  HttpClient,
  provideHttpClient,
  withInterceptors,
  withNoXsrfProtection,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Auth } from './auth';
import { Csrf } from './csrf';
import { csrfInterceptor, sessionInterceptor } from './interceptors';
import { Api } from '../api/api';
const user = {
  id: 1,
  displayName: 'Alice',
  email: 'alice@example.com',
  createdAt: '2026-11-27T00:00:00Z',
};
async function drain() {
  for (let i = 0; i < 12; i++) await Promise.resolve();
}
describe('Cookie authentication', () => {
  let http: HttpTestingController;
  let client: HttpClient;
  let auth: Auth;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(
          withNoXsrfProtection(),
          withInterceptors([sessionInterceptor, csrfInterceptor]),
        ),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    client = TestBed.inject(HttpClient);
    auth = TestBed.inject(Auth);
  });
  afterEach(() => http.verify());
  it('shares the masked CSRF handshake across mutations and quotes versions', async () => {
    TestBed.inject(Api).updateProject(7, 4, { name: 'A', description: '' }).subscribe();
    client.post('/api/projects/7/members', { email: 'a@example.com' }).subscribe();
    const handshake = http.expectOne('/api/csrf');
    expect(handshake.request.withCredentials).toBe(true);
    handshake.flush({ token: 'masked-token', headerName: 'X-XSRF-TOKEN' });
    await drain();
    const put = http.expectOne('/api/projects/7');
    expect(put.request.headers.get('If-Match')).toBe('"4"');
    expect(put.request.headers.get('X-XSRF-TOKEN')).toBe('masked-token');
    expect(put.request.withCredentials).toBe(true);
    put.flush({});
    const member = http.expectOne('/api/projects/7/members');
    expect(member.request.headers.get('X-XSRF-TOKEN')).toBe('masked-token');
    member.flush({});
  });
  it('recovers concurrent 401s with one refresh and retries once', async () => {
    auth.user.set(user);
    const responses: unknown[] = [];
    client.get('/api/projects').subscribe((value) => responses.push(value));
    client.get('/api/projects/7/summary').subscribe((value) => responses.push(value));
    http.expectOne('/api/projects').flush({}, { status: 401, statusText: 'Unauthorized' });
    http
      .expectOne('/api/projects/7/summary')
      .flush({}, { status: 401, statusText: 'Unauthorized' });
    http.expectOne('/api/users/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    await drain();
    http.expectOne('/api/csrf').flush({ token: 'csrf', headerName: 'X-XSRF-TOKEN' });
    await drain();
    const refresh = http.expectOne('/api/auth/refresh');
    expect(refresh.request.headers.get('X-XSRF-TOKEN')).toBe('csrf');
    refresh.flush(null);
    await drain();
    http.expectOne('/api/users/me').flush(user);
    await drain();
    http.expectOne('/api/projects').flush({});
    http.expectOne('/api/projects/7/summary').flush({});
    expect(responses.length).toBe(2);
  });
  it('clears the old CSRF handshake after login', async () => {
    const login = auth.login('alice@example.com', 'password123');
    http.expectOne('/api/csrf').flush({ token: 'old', headerName: 'X-XSRF-TOKEN' });
    await drain();
    http.expectOne('/api/auth/login').flush(user);
    await login;
    const next = TestBed.inject(Csrf).get();
    http.expectOne('/api/csrf').flush({ token: 'new', headerName: 'X-XSRF-TOKEN' });
    expect((await next).token).toBe('new');
  });
  it('does not recover a failed login or store credentials in the profile', async () => {
    const login = auth.login('alice@example.com', 'wrong').catch((error) => error);
    http.expectOne('/api/csrf').flush({ token: 'csrf', headerName: 'X-XSRF-TOKEN' });
    await drain();
    http
      .expectOne('/api/auth/login')
      .flush({ message: 'Invalid credentials' }, { status: 401, statusText: 'Unauthorized' });
    expect((await login).status).toBe(401);
    expect(auth.user()).toBe(null);
    http.expectNone('/api/auth/refresh');
  });
  it('does not send credentials or CSRF tokens to an external URL', () => {
    client.post('https://example.com/collect', {}).subscribe();
    const request = http.expectOne('https://example.com/collect');
    expect(request.request.withCredentials).toBe(false);
    expect(request.request.headers.has('X-XSRF-TOKEN')).toBe(false);
    request.flush({});
  });
});
