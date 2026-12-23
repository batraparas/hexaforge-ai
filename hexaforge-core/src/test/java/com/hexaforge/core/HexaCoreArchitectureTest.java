package com.hexaforge.core;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.hexaforge.core", importOptions = ImportOption.DoNotIncludeTests.class)
class HexaCoreArchitectureTest {

    @ArchTest
    static final ArchRule coreMustNotDependOnFrameworksOrSdks = noClasses()
        .that().resideInAPackage("com.hexaforge.core..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "org.springframework..",
            "com.fasterxml.jackson..",
            "tools.jackson..",
            "com.openai..",
            "com.anthropic..",
            "com.google..",
            "software.amazon..",
            "picocli.."
        );
}
