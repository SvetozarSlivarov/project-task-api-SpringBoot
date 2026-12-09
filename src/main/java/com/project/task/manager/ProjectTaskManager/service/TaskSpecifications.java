package com.project.task.manager.ProjectTaskManager.service;

import com.project.task.manager.ProjectTaskManager.domain.Project;
import com.project.task.manager.ProjectTaskManager.domain.Task;
import com.project.task.manager.ProjectTaskManager.domain.TaskPriority;
import com.project.task.manager.ProjectTaskManager.domain.TaskStatus;
import com.project.task.manager.ProjectTaskManager.web.dto.TaskFilterRequest;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class TaskSpecifications {

    private TaskSpecifications() {
    }

    static Specification<Task> matching(Project project, TaskFilterRequest filters, LocalDate today, Sort.Order sort) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("project"), project));
            if (filters.status() != null) {
                predicates.add(cb.equal(root.get("status"), filters.status()));
            }
            if (filters.priority() != null) {
                predicates.add(cb.equal(root.get("priority"), filters.priority()));
            }
            if (filters.assigneeId() != null) {
                predicates.add(cb.equal(root.get("assignee").get("id"), filters.assigneeId()));
            }
            if (filters.dueDateFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("dueDate"), filters.dueDateFrom()));
            }
            if (filters.dueDateTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("dueDate"), filters.dueDateTo()));
            }
            if (filters.overdue() != null) {
                // The explicit null check makes the negation include undated tasks.
                Predicate overdue = cb.and(
                        cb.isNotNull(root.get("dueDate")),
                        cb.lessThan(root.get("dueDate"), today),
                        cb.notEqual(root.get("status"), TaskStatus.DONE)
                );
                predicates.add(filters.overdue() ? overdue : cb.not(overdue));
            }
            if (filters.search() != null && !filters.search().isBlank()) {
                String pattern = "%" + escapeLike(filters.search().trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern, '!'),
                        cb.like(cb.lower(root.get("description")), pattern, '!')
                ));
            }

            if (query != null && query.getResultType() != Long.class) {
                List<Order> orders = new ArrayList<>();
                Expression<?> value = root.get(sort.getProperty());
                if (sort.getProperty().equals("dueDate")) {
                    // MySQL does not support NULLS LAST; use an explicit null rank.
                    orders.add(cb.asc(cb.<Integer>selectCase().when(cb.isNull(value), 1).otherwise(0)));
                } else if (sort.getProperty().equals("priority")) {
                    value = cb.<Integer>selectCase()
                            .when(cb.equal(root.get("priority"), TaskPriority.LOW), 0)
                            .when(cb.equal(root.get("priority"), TaskPriority.MEDIUM), 1)
                            .otherwise(2);
                } else if (sort.getProperty().equals("title")) {
                    value = cb.lower(root.get("title"));
                }
                orders.add(sort.isAscending() ? cb.asc(value) : cb.desc(value));
                orders.add(sort.isAscending() ? cb.asc(root.get("id")) : cb.desc(root.get("id")));
                query.orderBy(orders);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
