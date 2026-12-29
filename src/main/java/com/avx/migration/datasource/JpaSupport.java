package com.avx.migration.datasource;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import java.util.HashMap;

/**
 * Builds JPA infrastructure for a named data source.
 * <p>
 * Isolated in its own class so the library loads fine when Hibernate / spring-orm are not on the
 * classpath: this class is only touched after {@link #isAvailable()} returned {@code true}.
 */
final class JpaSupport {

    private JpaSupport() {
    }

    static boolean isAvailable() {
        ClassLoader cl = JpaSupport.class.getClassLoader();
        try {
            Class.forName("org.hibernate.SessionFactory", false, cl);
            Class.forName("org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean", false, cl);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    static EntityManagerFactory buildEntityManagerFactory(String name, DataSource dataSource, DataSourceProperties.Jpa jpa) {
        var vendor = new HibernateJpaVendorAdapter();
        vendor.setShowSql(jpa.isShowSql());

        var props = new HashMap<String, Object>();
        props.put("hibernate.hbm2ddl.auto", jpa.getDdlAuto());
        props.put("hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy");
        props.putAll(jpa.getProperties());

        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setPersistenceUnitName("dbm-" + name);
        factory.setDataSource(dataSource);
        factory.setPackagesToScan(jpa.getPackagesToScan().toArray(String[]::new));
        factory.setJpaVendorAdapter(vendor);
        factory.setJpaPropertyMap(props);
        factory.afterPropertiesSet();
        return factory.getObject();
    }

    static PlatformTransactionManager transactionManager(Object emf, DataSource dataSource) {
        var tm = new JpaTransactionManager((EntityManagerFactory) emf);
        tm.setDataSource(dataSource);
        tm.afterPropertiesSet();
        return tm;
    }

    static jakarta.persistence.EntityManager sharedEntityManager(EntityManagerFactory emf) {
        return org.springframework.orm.jpa.SharedEntityManagerCreator.createSharedEntityManager(emf);
    }

    static void close(Object emf) {
        ((EntityManagerFactory) emf).close();
    }
}
