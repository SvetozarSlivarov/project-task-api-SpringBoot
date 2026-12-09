import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import {
  Comment,
  Member,
  Page,
  Project,
  Query,
  Status,
  Summary,
  Task,
  TaskDraft,
  User,
} from './models';

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);
  private version(version: number) {
    return { headers: new HttpHeaders({ 'If-Match': '"' + version + '"' }) };
  }
  private params(query: Query) {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined && value !== null && value !== '') params = params.set(key, value);
    return { params };
  }
  projects(page = 0, size = 12) {
    return this.http.get<Page<Project>>('/api/projects', this.params({ page, size }));
  }
  project(id: number) {
    return this.http.get<Project>('/api/projects/' + id);
  }
  createProject(body: { name: string; description: string }) {
    return this.http.post<Project>('/api/projects', body);
  }
  updateProject(id: number, version: number, body: { name: string; description: string }) {
    return this.http.put<Project>('/api/projects/' + id, body, this.version(version));
  }
  deleteProject(id: number, version: number) {
    return this.http.delete<void>('/api/projects/' + id, this.version(version));
  }
  members(id: number) {
    return this.http.get<Member[]>('/api/projects/' + id + '/members');
  }
  lookup(email: string) {
    return this.http.get<User>('/api/users/lookup', this.params({ email }));
  }
  addMember(id: number, email: string) {
    return this.http.post<Member>('/api/projects/' + id + '/members', { email });
  }
  removeMember(id: number, userId: number) {
    return this.http.delete<void>('/api/projects/' + id + '/members/' + userId);
  }
  summary(id: number) {
    return this.http.get<Summary>('/api/projects/' + id + '/summary');
  }
  tasks(id: number, query: Query) {
    return this.http.get<Page<Task>>('/api/projects/' + id + '/tasks', this.params(query));
  }
  task(id: number, taskId: number) {
    return this.http.get<Task>('/api/projects/' + id + '/tasks/' + taskId);
  }
  createTask(id: number, body: TaskDraft) {
    return this.http.post<Task>('/api/projects/' + id + '/tasks', body);
  }
  updateTask(id: number, taskId: number, version: number, body: TaskDraft) {
    return this.http.put<Task>(
      '/api/projects/' + id + '/tasks/' + taskId,
      body,
      this.version(version),
    );
  }
  status(id: number, task: Task, status: Status) {
    return this.http.patch<Task>(
      '/api/projects/' + id + '/tasks/' + task.id + '/status',
      { status },
      this.version(task.version),
    );
  }
  deleteTask(id: number, task: Task) {
    return this.http.delete<void>(
      '/api/projects/' + id + '/tasks/' + task.id,
      this.version(task.version),
    );
  }
  comments(id: number, taskId: number, page = 0) {
    return this.http.get<Page<Comment>>(
      '/api/projects/' + id + '/tasks/' + taskId + '/comments',
      this.params({ page, size: 20 }),
    );
  }
  createComment(id: number, taskId: number, content: string) {
    return this.http.post<Comment>('/api/projects/' + id + '/tasks/' + taskId + '/comments', {
      content,
    });
  }
  updateComment(id: number, taskId: number, comment: Comment, content: string) {
    return this.http.put<Comment>(
      '/api/projects/' + id + '/tasks/' + taskId + '/comments/' + comment.id,
      { content },
      this.version(comment.version),
    );
  }
  deleteComment(id: number, taskId: number, comment: Comment) {
    return this.http.delete<void>(
      '/api/projects/' + id + '/tasks/' + taskId + '/comments/' + comment.id,
      this.version(comment.version),
    );
  }
}
