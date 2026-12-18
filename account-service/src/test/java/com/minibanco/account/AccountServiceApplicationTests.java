package com.minibanco.account;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mssqlserver.MSSQLServerContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(properties = {
		"spring.datasource.password=testcontainers",
		// O teste de contexto nao precisa de Kafka: desliga a criacao do topico.
		"spring.kafka.admin.auto-create=false"
})
@Testcontainers
class AccountServiceApplicationTests {

	@Container
	@ServiceConnection
	static final MSSQLServerContainer SQL_SERVER =
			new MSSQLServerContainer(DockerImageName.parse("mcr.microsoft.com/mssql/server:2022-latest"));

	@Test
	void contextLoads() {
	}

}
