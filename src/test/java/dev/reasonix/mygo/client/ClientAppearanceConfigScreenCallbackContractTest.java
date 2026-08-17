package dev.reasonix.mygo.client;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import org.junit.jupiter.api.Test;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAppearanceConfigScreenCallbackContractTest {
	private static final Path SCREEN_SOURCE = Path.of(
			"src", "client", "java", "dev", "reasonix", "mygo", "client",
			"ClientAppearanceConfigScreen.java"
	);

	@Test
	void styleWidgetUsesItsDeferredStyleCallbackFactory() throws IOException {
		ScreenAst screen = ScreenAst.parse(SCREEN_SOURCE);
		MethodInvocationTree create = screen.singleCycleButtonCreate("init", "builder");

		assertDedicatedFactoryCallback(
				create,
				"styleLayoutChangeCallback",
				List.of(),
				"style"
		);
		assertDeferredFactory(
				screen.singleMethod("styleLayoutChangeCallback"),
				"STYLE",
				"style"
		);
	}

	@Test
	void booleanToggleWidgetUsesItsDeferredToggleCallbackFactory() throws IOException {
		ScreenAst screen = ScreenAst.parse(SCREEN_SOURCE);
		MethodInvocationTree create = screen.singleCycleButtonCreate("toggle", "onOffBuilder");

		assertDedicatedFactoryCallback(
				create,
				"booleanToggleLayoutChangeCallback",
				List.of("update"),
				"boolean-toggle"
		);
		assertDeferredFactory(
				screen.singleMethod("booleanToggleLayoutChangeCallback"),
				"BOOLEAN_TOGGLE",
				"boolean-toggle"
		);
	}

	private static void assertDedicatedFactoryCallback(
			MethodInvocationTree create,
			String expectedFactory,
			List<String> expectedArguments,
			String callbackName
	) {
		List<? extends ExpressionTree> createArguments = create.getArguments();
		assertTrue(
				!createArguments.isEmpty(),
				() -> "The real " + callbackName + " CycleButton.create must have a callback argument"
		);
		ExpressionTree callback = createArguments.get(createArguments.size() - 1);
		MethodInvocationTree factoryCall = assertInstanceOf(
				MethodInvocationTree.class,
				callback,
				() -> "The real " + callbackName
						+ " CycleButton.create callback must be produced by " + expectedFactory + "(...)"
		);
		assertTrue(
				isCurrentInstanceCall(factoryCall, expectedFactory),
				() -> "The real " + callbackName
						+ " CycleButton.create callback must be produced by " + expectedFactory + "(...)"
		);
		assertTrue(
				factoryCall.getTypeArguments().isEmpty(),
				() -> expectedFactory + " must be called directly without explicit type arguments"
		);
		assertEquals(
				expectedArguments,
				factoryCall.getArguments().stream()
						.map(ClientAppearanceConfigScreenCallbackContractTest::identifierName)
						.toList(),
				() -> "The real " + callbackName + " callback factory arguments changed"
		);
	}

	private static void assertDeferredFactory(
			MethodTree callbackFactory,
			String expectedKind,
			String callbackName
	) {
		List<MethodInvocationTree> invocations = methodInvocations(callbackFactory.getBody());
		List<MethodInvocationTree> deferredCalls = invocations.stream()
				.filter(invocation -> invokedMethodName(invocation).equals("deferredLayoutChange"))
				.toList();
		assertEquals(
				1,
				deferredCalls.size(),
				() -> "The real " + callbackName
						+ " callback must defer through the shared gate exactly once"
		);

		MethodInvocationTree deferredCall = deferredCalls.getFirst();
		assertEquals(
				3,
				deferredCall.getArguments().size(),
				() -> "The real " + callbackName + " deferred call must keep change, gate, and kind arguments"
		);
		assertLayoutChangeKind(
				deferredCall.getArguments().get(2),
				expectedKind,
				callbackName
		);
		assertEquals(
				List.of(expectedKind),
				layoutChangeKinds(callbackFactory.getBody()),
				() -> "The real " + callbackName
						+ " callback factory must contain only LayoutChangeKind." + expectedKind
		);

		long directRebuilds = invocations.stream()
				.filter(invocation -> invokedMethodName(invocation).equals("rebuildWidgets"))
				.count();
		assertEquals(
				0,
				directRebuilds,
				() -> "The real " + callbackName + " callback must not rebuild synchronously"
		);
		assertTrue(
				methodReferences(callbackFactory.getBody()).stream()
						.noneMatch(reference -> reference.getName().contentEquals("rebuildWidgets")),
				() -> "The real " + callbackName
						+ " callback must not reference rebuildWidgets as a method value"
		);
	}

	private static void assertLayoutChangeKind(
			ExpressionTree kindArgument,
			String expectedKind,
			String callbackName
	) {
		MemberSelectTree kind = assertInstanceOf(
				MemberSelectTree.class,
				kindArgument,
				() -> "The real " + callbackName
						+ " callback must pass LayoutChangeKind." + expectedKind
		);
		assertEquals(
				"LayoutChangeKind",
				identifierName(kind.getExpression()),
				() -> "The real " + callbackName
						+ " callback must pass LayoutChangeKind." + expectedKind
		);
		assertEquals(
				expectedKind,
				kind.getIdentifier().toString(),
				() -> "The real " + callbackName
						+ " callback must pass LayoutChangeKind." + expectedKind
		);
	}

	private static boolean isCurrentInstanceCall(
			MethodInvocationTree invocation,
			String expectedMethod
	) {
		ExpressionTree methodSelect = invocation.getMethodSelect();
		if (methodSelect instanceof IdentifierTree identifier) {
			return identifier.getName().contentEquals(expectedMethod);
		}
		if (!(methodSelect instanceof MemberSelectTree member)
				|| !member.getIdentifier().contentEquals(expectedMethod)) {
			return false;
		}
		return member.getExpression() instanceof IdentifierTree owner
				&& owner.getName().contentEquals("this");
	}

	private static boolean isCycleButtonFactory(
			MethodInvocationTree create,
			String builderMethod
	) {
		if (!(create.getMethodSelect() instanceof MemberSelectTree createSelect)
				|| !createSelect.getIdentifier().contentEquals("create")) {
			return false;
		}
		ExpressionTree receiver = createSelect.getExpression();
		while (receiver instanceof MethodInvocationTree invocation) {
			if (!(invocation.getMethodSelect() instanceof MemberSelectTree member)) {
				return false;
			}
			if (member.getIdentifier().contentEquals(builderMethod)
					&& member.getExpression() instanceof IdentifierTree owner
					&& owner.getName().contentEquals("CycleButton")) {
				return true;
			}
			receiver = member.getExpression();
		}
		return false;
	}

	private static String invokedMethodName(MethodInvocationTree invocation) {
		ExpressionTree methodSelect = invocation.getMethodSelect();
		if (methodSelect instanceof IdentifierTree identifier) {
			return identifier.getName().toString();
		}
		if (methodSelect instanceof MemberSelectTree member) {
			return member.getIdentifier().toString();
		}
		return "";
	}

	private static String identifierName(ExpressionTree expression) {
		return expression instanceof IdentifierTree identifier
				? identifier.getName().toString()
				: "";
	}

	private static List<MethodInvocationTree> methodInvocations(Tree tree) {
		List<MethodInvocationTree> invocations = new ArrayList<>();
		new TreeScanner<Void, Void>() {
			@Override
			public Void visitMethodInvocation(MethodInvocationTree invocation, Void unused) {
				invocations.add(invocation);
				return super.visitMethodInvocation(invocation, unused);
			}
		}.scan(tree, null);
		return invocations;
	}

	private static List<MemberReferenceTree> methodReferences(Tree tree) {
		List<MemberReferenceTree> references = new ArrayList<>();
		new TreeScanner<Void, Void>() {
			@Override
			public Void visitMemberReference(MemberReferenceTree reference, Void unused) {
				references.add(reference);
				return super.visitMemberReference(reference, unused);
			}
		}.scan(tree, null);
		return references;
	}

	private static List<String> layoutChangeKinds(Tree tree) {
		List<String> kinds = new ArrayList<>();
		new TreeScanner<Void, Void>() {
			@Override
			public Void visitMemberSelect(MemberSelectTree member, Void unused) {
				if (member.getExpression() instanceof IdentifierTree owner
						&& owner.getName().contentEquals("LayoutChangeKind")) {
					kinds.add(member.getIdentifier().toString());
				}
				return super.visitMemberSelect(member, unused);
			}
		}.scan(tree, null);
		return kinds;
	}

	private record ScreenAst(ClassTree screenClass) {
		private static ScreenAst parse(Path sourcePath) throws IOException {
			JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
			assertNotNull(compiler, "The callback contract requires a full JDK compiler");
			DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
			try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(
					diagnostics,
					Locale.ROOT,
					StandardCharsets.UTF_8
			)) {
				Iterable<? extends JavaFileObject> files = fileManager.getJavaFileObjectsFromPaths(
						List.of(sourcePath)
				);
				JavacTask task = (JavacTask) compiler.getTask(
						null,
						fileManager,
						diagnostics,
						List.of("-proc:none"),
						null,
						files
				);
				List<CompilationUnitTree> units = new ArrayList<>();
				task.parse().forEach(units::add);
				assertTrue(
						diagnostics.getDiagnostics().stream()
								.noneMatch(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR),
						() -> "Screen source did not parse: " + diagnostics.getDiagnostics()
				);
				assertEquals(1, units.size(), "Expected exactly one parsed screen source unit");
				List<ClassTree> screens = units.getFirst().getTypeDecls().stream()
						.filter(ClassTree.class::isInstance)
						.map(ClassTree.class::cast)
						.filter(type -> type.getSimpleName().contentEquals(
								"ClientAppearanceConfigScreen"
						))
						.toList();
				assertEquals(1, screens.size(), "Missing ClientAppearanceConfigScreen AST");
				return new ScreenAst(screens.getFirst());
			}
		}

		private MethodTree singleMethod(String methodName) {
			List<MethodTree> methods = screenClass.getMembers().stream()
					.filter(MethodTree.class::isInstance)
					.map(MethodTree.class::cast)
					.filter(method -> method.getName().contentEquals(methodName))
					.toList();
			assertEquals(
					1,
					methods.size(),
					() -> "Expected exactly one screen method named " + methodName
			);
			return methods.getFirst();
		}

		private MethodInvocationTree singleCycleButtonCreate(
				String methodName,
				String builderMethod
		) {
			List<MethodInvocationTree> creates = methodInvocations(singleMethod(methodName).getBody())
					.stream()
					.filter(invocation -> isCycleButtonFactory(invocation, builderMethod))
					.toList();
			assertEquals(
					1,
					creates.size(),
					() -> "Expected exactly one CycleButton." + builderMethod
							+ "(...).create(...) invocation in " + methodName + "()"
			);
			return creates.getFirst();
		}
	}
}
