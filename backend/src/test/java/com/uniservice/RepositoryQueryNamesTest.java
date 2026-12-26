package com.uniservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.ResolvableType;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.parser.PartTree;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spring builds a query from each repository method's name when the app starts, and stops the app if a name does not
 * fit the entity (for example "...AndMonthsBefore", where "Before" is a keyword). Service tests mock repositories, so
 * they never see this. This test reads every name the same way Spring does, without a database.
 */
class RepositoryQueryNamesTest {

    private static final Pattern DERIVED = Pattern.compile("^(find|read|get|query|search|stream|count|exists|delete|remove)\\w*?By.*");

    @Test
    void everyDerivedQueryNameFitsItsEntity() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return definition.getMetadata().isInterface();
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(Repository.class));

        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (BeanDefinition definition : scanner.findCandidateComponents("com.uniservice")) {
            Class<?> repository = Class.forName(definition.getBeanClassName());
            Class<?> entity = ResolvableType.forClass(repository).as(Repository.class).resolveGeneric(0);
            if (entity == null) continue;
            for (Method method : repository.getDeclaredMethods()) {
                if (method.isDefault() || Modifier.isStatic(method.getModifiers()) || method.isAnnotationPresent(Query.class)
                        || !DERIVED.matcher(method.getName()).matches()) {
                    continue;
                }
                checked++;
                try {
                    new PartTree(method.getName(), entity);
                } catch (RuntimeException e) {
                    problems.add(repository.getSimpleName() + "." + method.getName() + ": " + e.getMessage());
                }
            }
        }

        assertThat(checked).as("derived query methods found").isGreaterThan(50);
        assertThat(problems).isEmpty();
    }
}
