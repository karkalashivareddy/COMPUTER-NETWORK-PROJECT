package ai.netsentinel.backend;

import org.springframework.boot.SpringApplication;

public class TestNetSentinelBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(NetSentinelBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
