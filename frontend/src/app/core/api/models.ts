export interface User {
  id: number;
  displayName: string;
  email: string;
  createdAt: string;
}
export interface Project {
  id: number;
  version: number;
  name: string;
  description: string | null;
  ownerId: number;
  ownerDisplayName: string;
  memberCount: number;
  createdAt: string;
  updatedAt: string;
}
export interface Member {
  userId: number;
  displayName: string;
  email: string;
  joinedAt: string;
}
export const STATUSES = ['TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE'] as const;
export type Status = (typeof STATUSES)[number];
export const PRIORITIES = ['LOW', 'MEDIUM', 'HIGH'] as const;
export type Priority = (typeof PRIORITIES)[number];
export const STATUS_LABELS: Record<Status, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  IN_REVIEW: 'In review',
  DONE: 'Done',
};
export interface Task {
  id: number;
  version: number;
  projectId: number;
  title: string;
  description: string | null;
  status: Status;
  priority: Priority;
  assigneeId: number | null;
  createdById: number;
  createdByDisplayName: string;
  dueDate: string | null;
  overdue: boolean;
  createdAt: string;
  updatedAt: string;
}
export interface TaskDraft {
  title: string;
  description: string;
  priority: Priority;
  assigneeId: number | null;
  dueDate: string | null;
}
export interface Comment {
  id: number;
  version: number;
  taskId: number;
  authorId: number;
  authorDisplayName: string;
  content: string;
  createdAt: string;
  updatedAt: string;
}
export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
export interface Summary {
  projectId: number;
  totalTasks: number;
  completedTasks: number;
  overdueTasks: number;
  undatedTasks: number;
  myOpenTasks: number;
}
export type Query = Record<string, string | number | boolean | null | undefined>;
export const emptyPage = <T>(): Page<T> => ({
  content: [],
  page: 0,
  size: 20,
  totalElements: 0,
  totalPages: 0,
});
